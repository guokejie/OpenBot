package com.openbot.connect.service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermission;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.EnumSet;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.openbot.connect.domain.GithubCredential;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class GithubCredentialStore {

    private static final byte FORMAT_VERSION = 1;
    private static final int KEY_BYTES = 32;
    private static final int NONCE_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final Path file;
    private final Path keyFile;
    private final ObjectMapper objectMapper;
    private final SecureRandom random = new SecureRandom();
    private GithubCredential cached;
    private boolean loaded;

    public GithubCredentialStore(ObjectMapper objectMapper,
            @Value("${openbot.github.credentials-file:${user.home}/.openbot/github-credentials.enc}") String file) {
        this.objectMapper = objectMapper;
        this.file = Path.of(file).toAbsolutePath().normalize();
        this.keyFile = this.file.resolveSibling(this.file.getFileName() + ".key");
    }

    public synchronized GithubCredential get() {
        if (loaded) {
            return cached;
        }
        loaded = true;
        if (!Files.exists(file)) {
            return null;
        }
        try {
            byte[] encrypted = Base64.getDecoder().decode(Files.readString(file, StandardCharsets.US_ASCII).strip());
            byte[] plain = decrypt(encrypted, readKey());
            JsonNode saved = objectMapper.readTree(plain);
            String token = saved.path("accessToken").asText();
            String login = saved.path("login").asText();
            String savedAt = saved.path("savedAt").asText();
            if (token.isBlank() || login.isBlank() || savedAt.isBlank()) {
                throw new IOException("GitHub credential is incomplete");
            }
            cached = new GithubCredential(token, login, Instant.parse(savedAt));
            return cached;
        } catch (IOException | GeneralSecurityException | IllegalArgumentException exception) {
            throw new IllegalStateException("GitHub 登录凭据无法读取，请删除凭据文件后重新连接", exception);
        }
    }

    public synchronized void save(String accessToken, String login, Instant savedAt) {
        try {
            byte[] plain = credentialJson(accessToken, login, savedAt);
            byte[] encrypted = encrypt(plain, encryptionKey());
            writePrivateFile(file, Base64.getEncoder().encodeToString(encrypted).getBytes(StandardCharsets.US_ASCII));
            cached = new GithubCredential(accessToken, login, savedAt);
            loaded = true;
        } catch (IOException | GeneralSecurityException exception) {
            throw new IllegalStateException("无法保存 GitHub 登录凭据", exception);
        }
    }

    public synchronized void clear() {
        try {
            Files.deleteIfExists(file);
            cached = null;
            loaded = true;
        } catch (IOException exception) {
            throw new IllegalStateException("无法清除 GitHub 登录凭据", exception);
        }
    }

    private byte[] credentialJson(String accessToken, String login, Instant savedAt) throws IOException {
        ObjectNode saved = objectMapper.createObjectNode();
        saved.put("accessToken", accessToken);
        saved.put("login", login);
        saved.put("savedAt", savedAt.toString());
        return objectMapper.writeValueAsBytes(saved);
    }

    private byte[] encryptionKey() throws IOException {
        if (Files.exists(keyFile)) {
            return readKey();
        }
        createDirectories(file.getParent());
        byte[] key = new byte[KEY_BYTES];
        random.nextBytes(key);
        writePrivateFile(keyFile, Base64.getEncoder().encode(key));
        return key;
    }

    private byte[] readKey() throws IOException {
        if (!Files.exists(keyFile)) {
            throw new IOException("GitHub credential key is missing");
        }
        byte[] key = Base64.getDecoder().decode(Files.readString(keyFile, StandardCharsets.US_ASCII).strip());
        if (key.length != KEY_BYTES) {
            throw new IOException("GitHub credential key is invalid");
        }
        return key;
    }

    private byte[] encrypt(byte[] plain, byte[] key) throws GeneralSecurityException {
        byte[] nonce = new byte[NONCE_BYTES];
        random.nextBytes(nonce);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_BITS, nonce));
        byte[] ciphertext = cipher.doFinal(plain);
        byte[] output = new byte[1 + nonce.length + ciphertext.length];
        output[0] = FORMAT_VERSION;
        System.arraycopy(nonce, 0, output, 1, nonce.length);
        System.arraycopy(ciphertext, 0, output, 1 + nonce.length, ciphertext.length);
        return output;
    }

    private byte[] decrypt(byte[] encrypted, byte[] key) throws GeneralSecurityException, IOException {
        if (encrypted.length <= 1 + NONCE_BYTES || encrypted[0] != FORMAT_VERSION) {
            throw new IOException("GitHub credential format is invalid");
        }
        byte[] nonce = new byte[NONCE_BYTES];
        byte[] ciphertext = new byte[encrypted.length - 1 - NONCE_BYTES];
        System.arraycopy(encrypted, 1, nonce, 0, NONCE_BYTES);
        System.arraycopy(encrypted, 1 + NONCE_BYTES, ciphertext, 0, ciphertext.length);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_BITS, nonce));
        return cipher.doFinal(ciphertext);
    }

    private void writePrivateFile(Path target, byte[] contents) throws IOException {
        createDirectories(target.getParent());
        Path temporary = Files.createTempFile(target.getParent(), target.getFileName().toString(), ".tmp");
        try {
            Files.write(temporary, contents, StandardOpenOption.TRUNCATE_EXISTING);
            setOwnerOnly(temporary);
            try {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
            setOwnerOnly(target);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private void createDirectories(Path directory) throws IOException {
        Files.createDirectories(directory);
        try {
            Files.setPosixFilePermissions(directory, EnumSet.of(
                    PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE,
                    PosixFilePermission.OWNER_EXECUTE));
        } catch (UnsupportedOperationException ignored) {
            // Windows and other non-POSIX file systems apply their own owner ACLs.
        }
    }

    private void setOwnerOnly(Path target) throws IOException {
        try {
            Files.setPosixFilePermissions(target, EnumSet.of(
                    PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE));
        } catch (UnsupportedOperationException ignored) {
            // Windows and other non-POSIX file systems apply their own owner ACLs.
        }
    }
}

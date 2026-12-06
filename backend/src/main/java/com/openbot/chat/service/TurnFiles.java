package com.openbot.chat.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.channels.Channels;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SecureDirectoryStream;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributeView;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import com.openbot.chat.domain.ChatException;
import com.openbot.chat.domain.ChatFile;
import org.springframework.web.multipart.MultipartFile;

final class TurnFiles {

    static final int MAX_FILES = 10;
    static final int MAX_BYTES = 25 * 1024 * 1024;
    private static final Set<String> EXTENSIONS = Set.of(".txt", ".md", ".csv");

    private final Path workspace;
    private final Path output;
    private final String prompt;

    private TurnFiles(Path workspace, Path output, String prompt) {
        this.workspace = workspace;
        this.output = output;
        this.prompt = prompt;
    }

    static List<ChatFile> uploads(List<MultipartFile> parts) {
        if (parts.size() > MAX_FILES) {
            throw badRequest("一次最多发送 10 个附件");
        }
        List<ChatFile> files = new ArrayList<>();
        int remaining = MAX_BYTES;
        for (MultipartFile part : parts) {
            String name = part.getOriginalFilename();
            if (!validName(name)) {
                throw badRequest("附件仅支持 .txt、.md、.csv，文件名不能包含路径或控制字符");
            }
            if (part.getSize() > remaining) {
                throw badRequest("附件总大小不能超过 25 MB");
            }
            try (InputStream input = part.getInputStream()) {
                byte[] content = read(input, remaining);
                files.add(new ChatFile(name, content));
                remaining -= content.length;
            } catch (IOException exception) {
                throw badRequest("无法读取附件，或附件总大小超过 25 MB");
            }
        }
        return files;
    }

    static TurnFiles prepare(Path workspace, String text, List<ChatFile> files) throws IOException {
        Files.createDirectories(workspace);
        Path root = workspace.toRealPath();
        Path directory = Files.createTempDirectory(root, ".openbot-files-");
        Path output = Files.createDirectory(directory.resolve("output"));
        StringBuilder prompt = new StringBuilder(text.isBlank()
                ? "The user sent the attached files without a message. Acknowledge them and ask what they would like you to do."
                : text);
        if (!files.isEmpty()) {
            Path input = Files.createDirectory(directory.resolve("input"));
            prompt.append("\n\nFiles attached by the user (paths relative to the workspace):");
            for (int index = 0; index < files.size(); index++) {
                ChatFile file = files.get(index);
                Path path = input.resolve((index + 1) + "-" + file.getName());
                Files.write(path, file.getContent(), StandardOpenOption.CREATE_NEW);
                prompt.append("\n<attached-file path=\"").append(attribute(root.relativize(path).toString()))
                        .append("\" name=\"").append(attribute(file.getName())).append("\" />");
            }
        }
        prompt.append("\n\nTo deliver a file to the user, save or copy the final .txt, .md, or .csv file")
                .append(" directly into ").append(root.relativize(output))
                .append(" (relative to the workspace). OpenBot will attach those files to your reply.")
                .append(" Only place files there that the user should receive. The limit is 10 files and 25 MB total.");
        return new TurnFiles(root, root.relativize(output), prompt.toString());
    }

    String prompt() {
        return prompt;
    }

    String outputPath() {
        return output.toString();
    }

    List<ChatFile> delivered() throws IOException {
        try (DirectoryStream<Path> root = Files.newDirectoryStream(workspace)) {
            if (root instanceof SecureDirectoryStream<Path> secureRoot) {
                try (SecureDirectoryStream<Path> directory = secureRoot.newDirectoryStream(
                        output.getName(0), LinkOption.NOFOLLOW_LINKS);
                     SecureDirectoryStream<Path> delivery = directory.newDirectoryStream(
                             output.getFileName(), LinkOption.NOFOLLOW_LINKS)) {
                    return readDelivery(delivery, delivery);
                }
            }
            Path delivery = workspace.resolve(output);
            if (!delivery.toRealPath().equals(delivery)) {
                throw new IOException("交付目录已改变");
            }
            try (DirectoryStream<Path> files = Files.newDirectoryStream(delivery)) {
                return readDelivery(files, null);
            }
        } catch (DirectoryIteratorException exception) {
            throw exception.getCause();
        }
    }

    private List<ChatFile> readDelivery(DirectoryStream<Path> entries, SecureDirectoryStream<Path> directory)
            throws IOException {
        List<ChatFile> files = new ArrayList<>();
        int remaining = MAX_BYTES;
        for (Path entry : entries) {
            Path leaf = entry.getFileName();
            String name = leaf.toString();
            if (!validName(name)) {
                continue;
            }
            Path path = workspace.resolve(output).resolve(leaf);
            BasicFileAttributes attributes = directory == null
                    ? Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS)
                    : directory.getFileAttributeView(leaf, BasicFileAttributeView.class, LinkOption.NOFOLLOW_LINKS)
                            .readAttributes();
            if (!attributes.isRegularFile()) {
                continue;
            }
            if (files.size() >= MAX_FILES || attributes.size() > remaining) {
                throw new IOException("Bot 产物最多 10 个文件，总大小不能超过 25 MB");
            }
            try (InputStream input = directory == null
                    ? Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)
                    : Channels.newInputStream(directory.newByteChannel(
                            leaf, Set.of(StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)))) {
                byte[] content = read(input, remaining);
                files.add(new ChatFile(name, content));
                remaining -= content.length;
            }
        }
        return files;
    }

    void removeEmptyOutput() {
        try (DirectoryStream<Path> root = Files.newDirectoryStream(workspace)) {
            if (root instanceof SecureDirectoryStream<Path> secureRoot) {
                Path batch = output.getName(0);
                try (SecureDirectoryStream<Path> directory = secureRoot.newDirectoryStream(
                        batch, LinkOption.NOFOLLOW_LINKS)) {
                    directory.deleteDirectory(output.getFileName());
                }
                secureRoot.deleteDirectory(batch);
            }
        } catch (IOException ignored) {
            // A nonempty directory contains working copies that the agent can reuse.
        }
    }

    private static byte[] read(InputStream input, int remaining) throws IOException {
        byte[] content = input.readNBytes(remaining + 1);
        if (content.length > remaining) {
            throw new IOException("文件超过大小限制");
        }
        return content;
    }

    private static boolean validName(String name) {
        if (name == null || name.startsWith(".") || name.indexOf('/') >= 0 || name.indexOf('\\') >= 0
                || name.indexOf(':') >= 0 || name.codePoints().anyMatch(Character::isISOControl)
                || name.getBytes(StandardCharsets.UTF_8).length > 200) {
            return false;
        }
        String lowercase = name.toLowerCase(Locale.ROOT);
        return EXTENSIONS.stream().anyMatch(lowercase::endsWith);
    }

    private static String attribute(String value) {
        return value.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private static ChatException badRequest(String message) {
        return new ChatException(ChatException.Reason.BAD_REQUEST, message);
    }
}

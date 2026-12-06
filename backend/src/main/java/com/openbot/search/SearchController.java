package com.openbot.search;

import java.util.List;

import com.openbot.common.ApiResponse;
import com.openbot.search.vo.SearchHitVo;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/search")
public class SearchController {

    private final SearchService search;

    public SearchController(SearchService search) {
        this.search = search;
    }

    @GetMapping
    public ApiResponse<List<SearchHitVo>> search(@RequestParam(name = "q", defaultValue = "") String query) {
        return ApiResponse.success(search.search(query).stream().map(SearchHitVo::from).toList());
    }
}

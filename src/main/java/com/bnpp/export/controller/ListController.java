package com.bnpp.export.controller;

import com.bnpp.export.dto.ListSummaryResponse;
import com.bnpp.export.repository.ListSummaryRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** The lists, one row each, for the menus and the Export page: no columns, so it stays small with thousands of lists. */
@RestController
@RequestMapping("/api/lists")
public class ListController {

    private final ListSummaryRepository lists;

    public ListController(ListSummaryRepository lists) {
        this.lists = lists;
    }

    /** Every list whose name contains {@code q} (all when blank), by name. */
    @GetMapping
    public List<ListSummaryResponse> list(@RequestParam(required = false) String q) {
        return lists.find(q);
    }
}

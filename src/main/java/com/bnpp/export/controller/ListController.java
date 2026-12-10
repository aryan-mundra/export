package com.bnpp.export.controller;

import com.bnpp.export.dto.ListPageResponse;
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

    /** A page of the lists whose name contains {@code q} (all when blank), by name; {@code limit} is at most 100. */
    @GetMapping
    public ListPageResponse list(@RequestParam(required = false) String q, @RequestParam(defaultValue = "0") int offset,
                                 @RequestParam(defaultValue = "25") int limit) {
        return lists.find(q, offset, limit);
    }
}

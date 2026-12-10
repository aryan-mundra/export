package com.bnpp.export.controller;

import com.bnpp.export.dto.DashboardResponse;
import com.bnpp.export.service.JobService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The dashboard. */
@RestController
@RequestMapping("/api")
public class SystemController {

    private final JobService jobs;

    public SystemController(JobService jobs) {
        this.jobs = jobs;
    }

    @GetMapping("/dashboard")
    public DashboardResponse dashboard() {
        return jobs.dashboard();
    }
}

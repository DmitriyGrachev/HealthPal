package com.fit.fitnessapp.analytics.application;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.reports.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class ReportScheduler {
    private final WeeklyReportOrchestrator weekly;
    private final MonthlyReportOrchestrator monthly;

    @Scheduled(cron = "${app.reports.weekly-cron:0 0 9 * * MON}")
    public void weekly() { weekly.generateWeeklyReports(); }

    @Scheduled(cron = "${app.reports.monthly-cron:0 0 10 1 * *}")
    public void monthly() { monthly.generateMonthlyReports(); }
}

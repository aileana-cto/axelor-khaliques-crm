package com.khaliques.crm.job;

import com.khaliques.crm.service.PropertyAutomationService;
import jakarta.inject.Inject;
import org.quartz.Job;
import org.quartz.JobExecutionContext;
import org.quartz.JobExecutionException;

/**
 * Daily job: flags properties that have reached their mid-build date and creates the retention
 * follow-up task.
 *
 * <p>Job class to register in Administration › Job Management › All Schedules:
 * {@code com.khaliques.crm.job.MidBuildReminderJob}
 */
public class MidBuildReminderJob implements Job {

  @Inject protected PropertyAutomationService propertyAutomationService;

  @Override
  public void execute(JobExecutionContext context) throws JobExecutionException {
    try {
      propertyAutomationService.runMidBuildReminders();
    } catch (Exception e) {
      throw new JobExecutionException(e);
    }
  }
}

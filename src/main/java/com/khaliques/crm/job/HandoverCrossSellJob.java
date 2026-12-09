package com.khaliques.crm.job;

import com.khaliques.crm.service.PropertyAutomationService;
import jakarta.inject.Inject;
import org.quartz.Job;
import org.quartz.JobExecutionContext;
import org.quartz.JobExecutionException;

/**
 * Daily job: flags properties approaching handover, creates the handover task and raises the Urban
 * Abode and Squid Energy opportunities on the same customer.
 *
 * <p>Job class to register in Administration › Job Management › All Schedules:
 * {@code com.khaliques.crm.job.HandoverCrossSellJob}
 */
public class HandoverCrossSellJob implements Job {

  @Inject protected PropertyAutomationService propertyAutomationService;

  @Override
  public void execute(JobExecutionContext context) throws JobExecutionException {
    try {
      propertyAutomationService.runHandoverCrossSell();
    } catch (Exception e) {
      throw new JobExecutionException(e);
    }
  }
}

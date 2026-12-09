package com.khaliques.crm.service;

import com.google.inject.ImplementedBy;

/**
 * Cross-sell automation for Khaliques Group.
 *
 * <p>Implements the two time-based triggers of the CRM Cross-Sell Workflow:
 *
 * <ul>
 *   <li>mid-build: once a construction milestone date is reached, flag the property and create the
 *       retention follow-up task;
 *   <li>handover: when handover approaches, flag the property, create the handover task and raise
 *       the Urban Abode and Squid Energy opportunities on the same customer.
 * </ul>
 */
@ImplementedBy(PropertyAutomationServiceImpl.class)
public interface PropertyAutomationService {

  /**
   * Creates mid-build follow-up tasks for properties that have reached their mid-build date.
   *
   * @return number of properties processed
   */
  int runMidBuildReminders();

  /**
   * Flags properties approaching handover and creates the cross-sell opportunities.
   *
   * @return number of properties processed
   */
  int runHandoverCrossSell();
}

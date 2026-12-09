package com.khaliques.crm.service;

import com.axelor.app.AppSettings;
import com.axelor.apps.base.AxelorException;
import com.axelor.apps.base.db.Company;
import com.axelor.apps.base.db.repo.CompanyRepository;
import com.axelor.apps.crm.db.Opportunity;
import com.axelor.apps.crm.db.repo.OpportunityRepository;
import com.axelor.apps.crm.service.OpportunitySequenceService;
import com.axelor.apps.crm.service.app.AppCrmService;
import com.axelor.apps.project.db.Project;
import com.axelor.apps.project.db.ProjectStatus;
import com.axelor.apps.project.db.ProjectTask;
import com.axelor.apps.project.db.repo.ProjectRepository;
import com.axelor.apps.project.db.repo.ProjectStatusRepository;
import com.axelor.apps.project.db.repo.ProjectTaskRepository;
import com.axelor.apps.project.service.ProjectTaskService;
import com.axelor.team.db.repo.TeamRepository;
import com.google.inject.persist.Transactional;
import jakarta.inject.Inject;
import java.time.LocalDate;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class PropertyAutomationServiceImpl implements PropertyAutomationService {

  protected static final Logger log =
      LoggerFactory.getLogger(PropertyAutomationServiceImpl.class);

  // --- configuration keys (axelor-config.properties) ---
  protected static final String CFG_MID_BUILD_DAYS = "khaliques.midbuild.days";
  protected static final String CFG_HANDOVER_LEAD_DAYS = "khaliques.handover.lead.days";
  protected static final int DEFAULT_MID_BUILD_DAYS = 120;
  protected static final int DEFAULT_HANDOVER_LEAD_DAYS = 30;

  // --- business constants, matching the CRM Cross-Sell Workflow document ---
  protected static final String STATUS_PURCHASED = "Purchased";
  protected static final String STATUS_UNDER_CONSTRUCTION = "Under construction";
  protected static final String STATUS_MID_BUILD = "Mid-build";
  protected static final String STATUS_NEARING_HANDOVER = "Nearing handover";
  protected static final String STATUS_HANDED_OVER = "Handed over";

  protected static final String TASK_WELCOME = "Welcome call";
  protected static final String TASK_MID_BUILD = "Mid-build follow-up call";
  protected static final String TASK_HANDOVER = "Handover — cross-sell review";
  protected static final String TASK_WARM_HANDOFF = "Warm handoff — introduce Urban Abode / Squid Energy";
  protected static final String TASK_CHECK_IN = "Relationship check-in (90 days)";

  protected static final String COMPANY_URBAN_ABODE = "KUA";
  protected static final String COMPANY_SQUID_ENERGY = "SQE";
  protected static final String TEAM_URBAN_ABODE = "UAS";
  protected static final String TEAM_SQUID_ENERGY = "SES";

  protected final ProjectRepository projectRepo;
  protected final ProjectTaskRepository projectTaskRepo;
  protected final ProjectStatusRepository projectStatusRepo;
  protected final OpportunityRepository opportunityRepo;
  protected final CompanyRepository companyRepo;
  protected final TeamRepository teamRepo;
  protected final ProjectTaskService projectTaskService;
  protected final OpportunitySequenceService opportunitySequenceService;
  protected final AppCrmService appCrmService;

  @Inject
  public PropertyAutomationServiceImpl(
      ProjectRepository projectRepo,
      ProjectTaskRepository projectTaskRepo,
      ProjectStatusRepository projectStatusRepo,
      OpportunityRepository opportunityRepo,
      CompanyRepository companyRepo,
      TeamRepository teamRepo,
      ProjectTaskService projectTaskService,
      OpportunitySequenceService opportunitySequenceService,
      AppCrmService appCrmService) {
    this.projectRepo = projectRepo;
    this.projectTaskRepo = projectTaskRepo;
    this.projectStatusRepo = projectStatusRepo;
    this.opportunityRepo = opportunityRepo;
    this.companyRepo = companyRepo;
    this.teamRepo = teamRepo;
    this.projectTaskService = projectTaskService;
    this.opportunitySequenceService = opportunitySequenceService;
    this.appCrmService = appCrmService;
  }

  @Override
  @Transactional
  public int runMidBuildReminders() {
    LocalDate today = LocalDate.now();
    int midBuildDays = getInt(CFG_MID_BUILD_DAYS, DEFAULT_MID_BUILD_DAYS);

    List<Project> projects =
        projectRepo
            .all()
            .filter(
                "self.clientPartner IS NOT NULL"
                    + " AND self.fromDate IS NOT NULL"
                    + " AND (self.projectStatus IS NULL OR self.projectStatus.isCompleted = false)")
            .fetch();

    int processed = 0;
    for (Project project : projects) {
      // Stage 1 — property purchase: welcome call and confirmation of the handover timeline.
      boolean modified = false;
      if (!hasTask(project, TASK_WELCOME)) {
        createTask(
            project,
            TASK_WELCOME,
            today,
            "Welcome call. Confirm the property details and the handover timeline, then flag the"
                + " record for the mid-build follow-up.");
        modified = true;
      }

      if (isStatus(project, STATUS_NEARING_HANDOVER) || isStatus(project, STATUS_HANDED_OVER)) {
        if (modified) {
          projectRepo.save(project);
          processed++;
        }
        continue;
      }

      LocalDate midBuildDate = project.getFromDate().toLocalDate().plusDays(midBuildDays);
      if (today.isBefore(midBuildDate)) {
        if (modified) {
          projectRepo.save(project);
          processed++;
        }
        continue;
      }

      if (!hasTask(project, TASK_MID_BUILD)) {
        createTask(
            project,
            TASK_MID_BUILD,
            midBuildDate,
            "Automatic mid-build follow-up. Call the customer, confirm construction progress and"
                + " expected completion date, then introduce Khaliques Urban Abode.");
        modified = true;
      }

      if (isStatus(project, STATUS_PURCHASED) || isStatus(project, STATUS_UNDER_CONSTRUCTION)) {
        setStatus(project, STATUS_MID_BUILD);
        modified = true;
      }

      if (modified) {
        projectRepo.save(project);
        processed++;
      }
    }

    log.info("Khaliques mid-build automation: {} propert(ies) processed", processed);
    return processed;
  }

  @Override
  @Transactional
  public int runHandoverCrossSell() {
    LocalDate today = LocalDate.now();
    int leadDays = getInt(CFG_HANDOVER_LEAD_DAYS, DEFAULT_HANDOVER_LEAD_DAYS);

    List<Project> projects =
        projectRepo
            .all()
            .filter(
                "self.clientPartner IS NOT NULL"
                    + " AND self.toDate IS NOT NULL"
                    + " AND (self.projectStatus IS NULL OR self.projectStatus.isCompleted = false)")
            .fetch();

    int processed = 0;
    for (Project project : projects) {
      if (isStatus(project, STATUS_HANDED_OVER)) {
        continue;
      }

      LocalDate handoverDate = project.getToDate().toLocalDate();
      LocalDate handoverAlertDate = handoverDate.minusDays(leadDays);

      String reference =
          project.getCode() != null && !project.getCode().isBlank()
              ? project.getCode()
              : project.getName();

      // Stage 4 — property delivered: close the property and schedule the warm handoff.
      if (!today.isBefore(handoverDate)) {
        if (!hasTask(project, TASK_WARM_HANDOFF)) {
          createTask(
              project,
              TASK_WARM_HANDOFF,
              today,
              "Property delivered. Introduce the customer to the named Urban Abode and Squid Energy"
                  + " contacts and confirm the next step.");
        }
        // Stage 5 — ongoing relationship: a periodic check-in on the full relationship.
        if (!hasTask(project, TASK_CHECK_IN)) {
          createTask(
              project,
              TASK_CHECK_IN,
              handoverDate.plusDays(90),
              "90-day relationship check-in across all Khaliques Group companies. Review the"
                  + " customer's experience and identify further cross-sell opportunities.");
        }
        ensureOpportunity(
            project, COMPANY_URBAN_ABODE, TEAM_URBAN_ABODE, "Interior design — " + reference);
        ensureOpportunity(
            project, COMPANY_SQUID_ENERGY, TEAM_SQUID_ENERGY, "Energy solutions — " + reference);
        setStatus(project, STATUS_HANDED_OVER);
        projectRepo.save(project);
        processed++;
        continue;
      }

      if (today.isBefore(handoverAlertDate)) {
        continue;
      }

      boolean modified = false;

      if (!isStatus(project, STATUS_NEARING_HANDOVER)) {
        setStatus(project, STATUS_NEARING_HANDOVER);
        modified = true;
      }

      if (!hasTask(project, TASK_HANDOVER)) {
        createTask(
            project,
            TASK_HANDOVER,
            handoverDate,
            "Handover approaching. Make the direct offer: Khaliques Urban Abode design"
                + " consultation and Squid Energy assessment for the new property.");
        modified = true;
      }

      modified |=
          ensureOpportunity(
              project, COMPANY_URBAN_ABODE, TEAM_URBAN_ABODE, "Interior design — " + reference);
      modified |=
          ensureOpportunity(
              project, COMPANY_SQUID_ENERGY, TEAM_SQUID_ENERGY, "Energy solutions — " + reference);

      if (modified) {
        projectRepo.save(project);
        processed++;
      }
    }

    log.info("Khaliques handover automation: {} propert(ies) processed", processed);
    return processed;
  }

  // --- helpers -------------------------------------------------------------------------------

  protected boolean ensureOpportunity(Project project, String companyCode, String teamCode, String name) {
    if (opportunityRepo
            .all()
            .filter("self.partner.id = ?1 AND self.name = ?2", project.getClientPartner().getId(), name)
            .fetchOne()
        != null) {
      return false;
    }

    Company company = companyRepo.all().filter("self.code = ?1", companyCode).fetchOne();
    if (company == null) {
      log.warn("Khaliques automation: company {} not found, skipping {}", companyCode, name);
      return false;
    }

    Opportunity opportunity = new Opportunity();
    opportunity.setName(name);
    opportunity.setPartner(project.getClientPartner());
    opportunity.setCompany(company);
    opportunity.setUser(project.getAssignedTo());
    opportunity.setExpectedCloseDate(project.getToDate().toLocalDate());
    opportunity.setDescription(
        "Cross-sell opportunity created automatically from property " + project.getCode() + ".");
    opportunity.setTeam(teamRepo.all().filter("self.code = ?1", teamCode).fetchOne());

    try {
      if (appCrmService.getAppCrm() != null) {
        opportunity.setOpportunityStatus(appCrmService.getAppCrm().getOpportunityDefaultStatus());
      }
    } catch (Exception e) {
      log.warn("Khaliques automation: unable to read default opportunity status", e);
    }

    try {
      opportunitySequenceService.setSequence(opportunity);
    } catch (AxelorException e) {
      log.warn("Khaliques automation: no opportunity sequence for company {}", companyCode, e);
    }

    opportunityRepo.save(opportunity);
    return true;
  }

  protected boolean hasTask(Project project, String taskName) {
    return projectTaskRepo
            .all()
            .filter("self.project.id = ?1 AND self.name = ?2", project.getId(), taskName)
            .fetchOne()
        != null;
  }

  protected void createTask(Project project, String name, LocalDate date, String description) {
    ProjectTask task = projectTaskService.create(name, project, project.getAssignedTo());
    task.setTaskDate(date);
    task.setDescription(description);
    projectTaskRepo.save(task);
  }

  protected boolean isStatus(Project project, String statusName) {
    ProjectStatus status = project.getProjectStatus();
    return status != null && statusName.equalsIgnoreCase(status.getName());
  }

  protected void setStatus(Project project, String statusName) {
    ProjectStatus status = projectStatusRepo.all().filter("self.name = ?1", statusName).fetchOne();
    if (status == null) {
      log.warn("Khaliques automation: project status '{}' not found", statusName);
      return;
    }
    project.setProjectStatus(status);
  }

  protected int getInt(String key, int defaultValue) {
    String value = AppSettings.get().get(key);
    if (value == null || value.isBlank()) {
      return defaultValue;
    }
    try {
      return Integer.parseInt(value.trim());
    } catch (NumberFormatException e) {
      log.warn("Khaliques automation: invalid integer for {}: {}", key, value);
      return defaultValue;
    }
  }
}

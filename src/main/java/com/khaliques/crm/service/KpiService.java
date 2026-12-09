package com.khaliques.crm.service;

import com.axelor.apps.base.db.Partner;
import com.axelor.apps.crm.db.Opportunity;
import com.axelor.apps.crm.db.OpportunityStatus;
import com.axelor.apps.crm.db.repo.OpportunityRepository;
import com.khaliques.crm.db.Property;
import com.khaliques.crm.db.repo.PropertyRepository;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Computes the four cross-sell KPIs of the Khaliques Group CRM workflow:
 *
 * <ul>
 *   <li>% of construction clients offered a design consultation;
 *   <li>% of those offers converted to a booked consultation;
 *   <li>% of construction clients who also take a Squid Energy solution;
 *   <li>average number of Group companies per client profile.
 * </ul>
 */
@Singleton
public class KpiService {

  protected static final String COMPANY_URBAN_ABODE = "KUA";
  protected static final String COMPANY_SQUID_ENERGY = "SQE";

  protected static final String STATUS_CONSULTATION_BOOKED = "Consultation booked";
  protected static final String STATUS_QUOTE_SENT = "Quote sent";
  protected static final String STATUS_WON = "Won";
  protected static final String STATUS_LOST = "Lost";

  @Inject protected PropertyRepository propertyRepo;
  @Inject protected OpportunityRepository opportunityRepo;

  public int propertyCount() {
    return propertyRepo.all().filter("self.customer IS NOT NULL").fetch().size();
  }

  public int clientCount() {
    return clientIds().size();
  }

  public int designOfferCount() {
    return designOfferClientIds().size();
  }

  public int bookedCount() {
    int count = 0;
    for (Opportunity opportunity : urbanAbodeOpportunities()) {
      if (isBooked(opportunity)) {
        count++;
      }
    }
    return count;
  }

  public int energyCount() {
    return energyClientIds().size();
  }

  public BigDecimal designOfferedPct() {
    return percentage(designOfferClientIds().size(), clientIds().size());
  }

  public BigDecimal consultationConversionPct() {
    int offers = urbanAbodeOpportunities().size();
    return percentage(bookedCount(), offers);
  }

  public BigDecimal energyAttachPct() {
    return percentage(energyClientIds().size(), clientIds().size());
  }

  public BigDecimal avgCompaniesPerClient() {
    Set<Long> clients = clientIds();
    if (clients.isEmpty()) {
      return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
    }
    Map<Long, Set<String>> companiesByClient = new HashMap<>();
    for (Long id : clients) {
      Set<String> codes = new HashSet<>();
      codes.add("KGL"); // the property purchase itself
      companiesByClient.put(id, codes);
    }
    for (Opportunity opportunity : opportunityRepo.all().filter("self.partner IS NOT NULL").fetch()) {
      Long clientId = opportunity.getPartner().getId();
      Set<String> codes = companiesByClient.get(clientId);
      if (codes != null && opportunity.getCompany() != null) {
        codes.add(opportunity.getCompany().getCode());
      }
    }
    int total = 0;
    for (Set<String> codes : companiesByClient.values()) {
      total += codes.size();
    }
    return BigDecimal.valueOf(total)
        .divide(BigDecimal.valueOf(clients.size()), 2, RoundingMode.HALF_UP);
  }

  public String scope() {
    return propertyCount() + " properties · " + clientCount() + " clients in the register";
  }

  // ------------------------------------------------------------------ helpers

  protected Set<Long> clientIds() {
    Set<Long> ids = new HashSet<>();
    for (Property property : properties()) {
      ids.add(property.getCustomer().getId());
    }
    return ids;
  }

  protected Set<Long> designOfferClientIds() {
    Set<Long> clients = clientIds();
    Set<Long> ids = new HashSet<>();
    for (Opportunity opportunity : urbanAbodeOpportunities()) {
      if (opportunity.getPartner() != null && clients.contains(opportunity.getPartner().getId())) {
        ids.add(opportunity.getPartner().getId());
      }
    }
    return ids;
  }

  protected Set<Long> energyClientIds() {
    Set<Long> clients = clientIds();
    Set<Long> ids = new HashSet<>();
    for (Opportunity opportunity : squidEnergyOpportunities()) {
      if (opportunity.getPartner() != null
          && clients.contains(opportunity.getPartner().getId())
          && !isLost(opportunity)) {
        ids.add(opportunity.getPartner().getId());
      }
    }
    return ids;
  }

  protected List<Property> properties() {
    return propertyRepo.all().filter("self.customer IS NOT NULL").fetch();
  }

  protected List<Opportunity> urbanAbodeOpportunities() {
    return opportunityRepo.all().filter("self.company.code = :code").bind("code", COMPANY_URBAN_ABODE).fetch();
  }

  protected List<Opportunity> squidEnergyOpportunities() {
    return opportunityRepo.all().filter("self.company.code = :code").bind("code", COMPANY_SQUID_ENERGY).fetch();
  }

  protected boolean isBooked(Opportunity opportunity) {
    OpportunityStatus status = opportunity.getOpportunityStatus();
    if (status == null || status.getName() == null) {
      return false;
    }
    String name = status.getName();
    return STATUS_CONSULTATION_BOOKED.equals(name)
        || STATUS_QUOTE_SENT.equals(name)
        || STATUS_WON.equals(name);
  }

  protected boolean isLost(Opportunity opportunity) {
    OpportunityStatus status = opportunity.getOpportunityStatus();
    return status != null && STATUS_LOST.equals(status.getName());
  }

  protected BigDecimal percentage(int part, int total) {
    if (total <= 0) {
      return BigDecimal.ZERO.setScale(1, RoundingMode.HALF_UP);
    }
    return BigDecimal.valueOf(part)
        .multiply(BigDecimal.valueOf(100))
        .divide(BigDecimal.valueOf(total), 1, RoundingMode.HALF_UP);
  }
}

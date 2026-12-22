package com.monday.app.administration.service;

import com.monday.app.administration.dto.CreatePersonRequest;
import com.monday.app.administration.dto.PersonDto;
import com.monday.app.administration.dto.UpdatePersonRequest;
import com.monday.app.administration.entity.AdministrationImportantDate;
import com.monday.app.administration.entity.AdministrationPerson;
import com.monday.app.administration.repository.AdministrationImportantDateRepository;
import com.monday.app.administration.repository.AdministrationPersonRepository;
import com.monday.app.shared.cache.CacheInvalidationService;
import com.monday.app.shared.cache.CacheNames;
import com.monday.app.shared.exception.ResourceNotFoundException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class AdministrationPersonService {

    private final AdministrationPersonRepository personRepository;
    private final AdministrationImportantDateRepository dateRepository;
    private CacheInvalidationService cacheInvalidationService;

    public AdministrationPersonService(AdministrationPersonRepository personRepository,
                                       AdministrationImportantDateRepository dateRepository) {
        this.personRepository = personRepository;
        this.dateRepository = dateRepository;
    }

    @Autowired(required = false)
    public void setCacheInvalidationService(CacheInvalidationService cacheInvalidationService) {
        this.cacheInvalidationService = cacheInvalidationService;
    }

    @Transactional(readOnly = true)
    public List<PersonDto> getPeople(String query, Boolean archived) {
        return personRepository.search(query, archived).stream()
                .map(this::toDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public PersonDto getById(UUID id) {
        AdministrationPerson person = personRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Administration person not found: " + id));
        return toDto(person);
    }

    @Transactional
    public PersonDto create(CreatePersonRequest req) {
        AdministrationPerson p = new AdministrationPerson();
        p.setDisplayName(req.displayName().trim());
        p.setRelationshipLabel(req.relationshipLabel() != null ? req.relationshipLabel().trim() : null);
        p.setBirthday(req.birthday());
        p.setContactInformation(req.contactInformation());
        p.setNotes(req.notes());

        AdministrationPerson saved = personRepository.save(p);

        // If birthday provided, create an automatic ImportantDate occasion for this person
        if (req.birthday() != null) {
            createBirthdayOccasion(saved);
        }

        evictAdminCaches();
        return toDto(saved);
    }

    public record ImportPeopleResult(int importedCount, int skippedCount, List<String> errors, List<PersonDto> people) {}

    @Transactional
    public ImportPeopleResult importPeople(List<CreatePersonRequest> requests) {
        List<PersonDto> imported = new java.util.ArrayList<>();
        List<String> errors = new java.util.ArrayList<>();
        int skipped = 0;

        if (requests != null) {
            for (int i = 0; i < requests.size(); i++) {
                CreatePersonRequest req = requests.get(i);
                if (req == null || req.displayName() == null || req.displayName().isBlank()) {
                    skipped++;
                    errors.add("Row " + (i + 1) + ": Display name is required");
                    continue;
                }
                AdministrationPerson p = new AdministrationPerson();
                p.setDisplayName(req.displayName().trim());
                p.setRelationshipLabel(req.relationshipLabel() != null && !req.relationshipLabel().isBlank() ? req.relationshipLabel().trim() : null);
                p.setBirthday(req.birthday());
                p.setContactInformation(req.contactInformation() != null && !req.contactInformation().isBlank() ? req.contactInformation().trim() : null);
                p.setNotes(req.notes() != null && !req.notes().isBlank() ? req.notes().trim() : null);

                AdministrationPerson saved = personRepository.save(p);
                if (req.birthday() != null) {
                    createBirthdayOccasion(saved);
                }
                imported.add(toDto(saved));
            }
        }

        if (!imported.isEmpty()) {
            evictAdminCaches();
        }
        return new ImportPeopleResult(imported.size(), skipped, errors, imported);
    }

    @Transactional
    public PersonDto update(UUID id, UpdatePersonRequest req) {
        AdministrationPerson p = personRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Administration person not found: " + id));

        String previousDisplayName = p.getDisplayName();

        if (req.displayName() != null && !req.displayName().isBlank()) p.setDisplayName(req.displayName().trim());
        if (req.relationshipLabel() != null) p.setRelationshipLabel(req.relationshipLabel().trim());
        if (req.birthday() != null) p.setBirthday(req.birthday());
        if (req.contactInformation() != null) p.setContactInformation(req.contactInformation());
        if (req.notes() != null) p.setNotes(req.notes());

        AdministrationPerson updated = personRepository.update(p);
        syncBirthdayOccasion(updated, previousDisplayName, req.birthday() != null);
        evictAdminCaches();
        return toDto(updated);
    }

    @Transactional
    public void archive(UUID id) {
        personRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Administration person not found: " + id));
        personRepository.archive(id);
        evictAdminCaches();
    }

    @Transactional
    public void unarchive(UUID id) {
        personRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Administration person not found: " + id));
        personRepository.unarchive(id);
        evictAdminCaches();
    }

    @Transactional
    public void delete(UUID id) {
        personRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Administration person not found: " + id));
        personRepository.deleteById(id);
        evictAdminCaches();
    }

    private void createBirthdayOccasion(AdministrationPerson person) {
        AdministrationImportantDate bday = new AdministrationImportantDate();
        bday.setTitle(person.getDisplayName() + "'s Birthday");
        bday.setDescription("Annual birthday occasion for " + person.getDisplayName());
        bday.setDate(person.getBirthday());
        bday.setDateType("BIRTHDAY");
        bday.setPersonId(person.getId());
        bday.setRecurrenceType("ANNUAL");
        bday.setReminderLeadDays(3);
        AdministrationImportantDate savedBday = dateRepository.save(bday);
        if (savedBday != null && savedBday.getId() != null) {
            dateRepository.replaceLinkedPeople(savedBday.getId(), List.of(person.getId()));
        }
    }

    private void syncBirthdayOccasion(AdministrationPerson updated, String previousDisplayName, boolean birthdayProvided) {
        boolean nameChanged = previousDisplayName != null && !previousDisplayName.equals(updated.getDisplayName());
        if (!birthdayProvided && !nameChanged) {
            return;
        }

        List<AdministrationImportantDate> birthdayOccasions = dateRepository.findByPersonId(updated.getId(), false).stream()
                .filter(d -> "BIRTHDAY".equalsIgnoreCase(d.getDateType()))
                .toList();

        if (birthdayOccasions.isEmpty()) {
            if (birthdayProvided && updated.getBirthday() != null) {
                createBirthdayOccasion(updated);
            }
            return;
        }

        String previousDefaultTitle = previousDisplayName != null ? previousDisplayName + "'s Birthday" : null;
        for (AdministrationImportantDate occasion : birthdayOccasions) {
            boolean changed = false;
            if (birthdayProvided && updated.getBirthday() != null && !updated.getBirthday().equals(occasion.getDate())) {
                occasion.setDate(updated.getBirthday());
                changed = true;
            }
            if (nameChanged && (occasion.getTitle() == null || occasion.getTitle().equals(previousDefaultTitle))) {
                occasion.setTitle(updated.getDisplayName() + "'s Birthday");
                occasion.setDescription("Annual birthday occasion for " + updated.getDisplayName());
                changed = true;
            }
            if (changed) {
                dateRepository.update(occasion);
            }
        }
    }

    private void evictAdminCaches() {
        if (cacheInvalidationService != null) {
            cacheInvalidationService.evictAllAfterCommit(
                    CacheNames.ADMIN_OVERVIEW,
                    CacheNames.HOME_DASHBOARD,
                    CacheNames.TODAY_AGENDA
            );
        }
    }

    private PersonDto toDto(AdministrationPerson p) {
        int occasions = personRepository.countOccasions(p.getId());
        return new PersonDto(
                p.getId(),
                p.getDisplayName(),
                p.getRelationshipLabel(),
                p.getBirthday(),
                p.getContactInformation(),
                p.getNotes(),
                occasions,
                p.getArchivedAt(),
                p.getCreatedAt(),
                p.getUpdatedAt()
        );
    }
}

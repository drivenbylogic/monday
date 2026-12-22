package com.monday.app.administration.service;

import com.monday.app.administration.dto.CreateImportantDateRequest;
import com.monday.app.administration.dto.ImportantDateDto;
import com.monday.app.administration.dto.UpdateImportantDateRequest;
import com.monday.app.administration.entity.AdministrationImportantDate;
import com.monday.app.administration.repository.AdministrationImportantDateRepository;
import com.monday.app.administration.repository.AdministrationPersonRepository;
import com.monday.app.administration.util.AdministrationDateUtils;
import com.monday.app.shared.cache.CacheInvalidationService;
import com.monday.app.shared.cache.CacheNames;
import com.monday.app.shared.exception.ResourceNotFoundException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Service
public class AdministrationImportantDateService {

    private final AdministrationImportantDateRepository repository;
    private AdministrationPersonRepository personRepository;
    private CacheInvalidationService cacheInvalidationService;

    public AdministrationImportantDateService(AdministrationImportantDateRepository repository) {
        this.repository = repository;
    }

    @Autowired(required = false)
    public void setPersonRepository(AdministrationPersonRepository personRepository) {
        this.personRepository = personRepository;
    }

    @Autowired(required = false)
    public void setCacheInvalidationService(CacheInvalidationService cacheInvalidationService) {
        this.cacheInvalidationService = cacheInvalidationService;
    }

    @Transactional(readOnly = true)
    public List<ImportantDateDto> getDates(String query, String dateType, Boolean archived) {
        LocalDate today = LocalDate.now();
        return toDtos(repository.search(query, dateType, archived), today).stream()
                .sorted(Comparator.comparingLong(ImportantDateDto::daysRemaining))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ImportantDateDto> getByPersonId(UUID personId, boolean includeArchived) {
        LocalDate today = LocalDate.now();
        return toDtos(repository.findByPersonId(personId, includeArchived), today).stream()
                .sorted(Comparator.comparingLong(ImportantDateDto::daysRemaining))
                .toList();
    }

    @Transactional(readOnly = true)
    public ImportantDateDto getById(UUID id) {
        AdministrationImportantDate date = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Administration important date not found: " + id));
        return toDto(date, LocalDate.now());
    }

    @Transactional
    public ImportantDateDto create(CreateImportantDateRequest req) {
        List<UUID> personIds = req.resolvePersonIds();
        AdministrationImportantDate d = new AdministrationImportantDate();
        d.setTitle(req.title().trim());
        d.setDescription(req.description());
        d.setDate(req.resolveDate());
        d.setDateType(req.dateType() != null ? req.dateType().toUpperCase().trim() : "ANNUAL");
        d.setPersonId(personIds.isEmpty() ? null : personIds.get(0));
        d.setRecurrenceType(req.recurrenceType() != null ? req.recurrenceType().toUpperCase().trim() : "ANNUAL");
        d.setRecurrenceRule(req.recurrenceRule());
        d.setReminderLeadDays(req.reminderLeadDays() != null ? req.reminderLeadDays() : 1);

        AdministrationImportantDate saved = repository.save(d);
        repository.replaceLinkedPeople(saved.getId(), personIds);
        syncPersonBirthdayIfApplicable(saved, personIds);
        evictAdminCaches();
        return toDto(saved, LocalDate.now());
    }

    @Transactional
    public ImportantDateDto update(UUID id, UpdateImportantDateRequest req) {
        AdministrationImportantDate d = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Administration important date not found: " + id));

        List<UUID> requestedPersonIds = req.resolvePersonIdsOrNull();
        if (req.title() != null && !req.title().isBlank()) d.setTitle(req.title().trim());
        if (req.description() != null) d.setDescription(req.description());
        if (req.date() != null) d.setDate(req.date());
        if (req.dateType() != null) d.setDateType(req.dateType().toUpperCase().trim());
        if (requestedPersonIds != null) {
            d.setPersonId(requestedPersonIds.isEmpty() ? null : requestedPersonIds.get(0));
        }
        if (req.recurrenceType() != null) d.setRecurrenceType(req.recurrenceType().toUpperCase().trim());
        if (req.recurrenceRule() != null) d.setRecurrenceRule(req.recurrenceRule());
        if (req.reminderLeadDays() != null) d.setReminderLeadDays(req.reminderLeadDays());

        AdministrationImportantDate updated = repository.update(d);
        if (requestedPersonIds != null) {
            repository.replaceLinkedPeople(updated.getId(), requestedPersonIds);
        }
        if (req.date() != null) {
            List<UUID> syncIds = requestedPersonIds != null
                    ? requestedPersonIds
                    : (updated.getPersonId() != null ? List.of(updated.getPersonId()) : List.of());
            syncPersonBirthdayIfApplicable(updated, syncIds);
        }
        evictAdminCaches();
        return toDto(updated, LocalDate.now());
    }

    @Transactional
    public void archive(UUID id) {
        repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Administration important date not found: " + id));
        repository.archive(id);
        evictAdminCaches();
    }

    @Transactional
    public void unarchive(UUID id) {
        repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Administration important date not found: " + id));
        repository.unarchive(id);
        evictAdminCaches();
    }

    @Transactional
    public void delete(UUID id) {
        repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Administration important date not found: " + id));
        repository.deleteById(id);
        evictAdminCaches();
    }

    private void syncPersonBirthdayIfApplicable(AdministrationImportantDate date, List<UUID> personIds) {
        if (personRepository == null || personIds == null || personIds.isEmpty() || date.getDate() == null) {
            return;
        }
        if (!"BIRTHDAY".equalsIgnoreCase(date.getDateType())) {
            return;
        }
        for (UUID pid : personIds) {
            if (pid == null) continue;
            personRepository.findById(pid).ifPresent(person -> {
                if (!date.getDate().equals(person.getBirthday())) {
                    person.setBirthday(date.getDate());
                    personRepository.update(person);
                }
            });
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

    @Transactional(readOnly = true)
    public List<ImportantDateDto> getUpcomingOccasions(int limit) {
        LocalDate today = LocalDate.now();
        return toDtos(repository.findAll(false), today).stream()
                .sorted(Comparator.comparingLong(ImportantDateDto::daysRemaining))
                .limit(limit)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ImportantDateDto> getOccasionsForDate(LocalDate date) {
        if (date == null) date = LocalDate.now();
        final LocalDate targetDate = date;
        return toDtos(repository.findAll(false), targetDate).stream()
                .filter(dto -> dto.nextOccurrence() != null && dto.nextOccurrence().isEqual(targetDate))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ImportantDateDto> getUpcomingOccasionsForDate(LocalDate referenceDate, int maxDaysAhead) {
        if (referenceDate == null) referenceDate = LocalDate.now();
        return toDtos(repository.findAll(false), referenceDate).stream()
                .filter(dto -> dto.daysRemaining() >= 0 && dto.daysRemaining() <= maxDaysAhead)
                .sorted(Comparator.comparingLong(ImportantDateDto::daysRemaining))
                .toList();
    }

    private List<ImportantDateDto> toDtos(List<AdministrationImportantDate> dates, LocalDate today) {
        if (dates == null || dates.isEmpty()) {
            return List.of();
        }
        List<UUID> dateIds = dates.stream()
                .map(AdministrationImportantDate::getId)
                .filter(Objects::nonNull)
                .toList();
        Map<UUID, List<AdministrationImportantDateRepository.LinkedPerson>> linkedMap =
                repository.findLinkedPeopleByDateIds(dateIds);
        return dates.stream()
                .map(d -> toDtoWithLinked(d, today, linkedMap.get(d.getId())))
                .toList();
    }

    public ImportantDateDto toDto(AdministrationImportantDate d, LocalDate today) {
        List<AdministrationImportantDateRepository.LinkedPerson> linked = d.getId() != null
                ? repository.findLinkedPeopleByDateIds(List.of(d.getId())).get(d.getId())
                : null;
        return toDtoWithLinked(d, today, linked);
    }

    private ImportantDateDto toDtoWithLinked(
            AdministrationImportantDate d,
            LocalDate today,
            List<AdministrationImportantDateRepository.LinkedPerson> linked
    ) {
        LocalDate nextOccurrence = AdministrationDateUtils.calculateNextImportantDateOccurrence(
                d.getDate(), d.getRecurrenceType(), today);
        long daysRemaining = nextOccurrence != null
                ? AdministrationDateUtils.calculateDaysRemaining(nextOccurrence, today)
                : 0;
        boolean isUpcomingSoon = daysRemaining >= 0 && daysRemaining <= d.getReminderLeadDays();

        List<UUID> personIds;
        List<String> personNames;
        if (linked != null && !linked.isEmpty()) {
            personIds = linked.stream().map(AdministrationImportantDateRepository.LinkedPerson::id).toList();
            personNames = linked.stream()
                    .map(AdministrationImportantDateRepository.LinkedPerson::displayName)
                    .filter(Objects::nonNull)
                    .toList();
        } else if (d.getPersonId() != null) {
            personIds = List.of(d.getPersonId());
            String singleName = repository.findPersonName(d.getPersonId());
            personNames = singleName != null ? List.of(singleName) : List.of();
        } else {
            personIds = List.of();
            personNames = List.of();
        }

        UUID primaryPersonId = personIds.isEmpty() ? d.getPersonId() : personIds.get(0);
        String joinedPersonName = personNames.isEmpty() ? null : String.join(", ", personNames);

        return new ImportantDateDto(
                d.getId(),
                d.getTitle(),
                d.getDescription(),
                d.getDate(),
                d.getDateType(),
                primaryPersonId,
                joinedPersonName,
                personIds,
                personNames,
                d.getRecurrenceType(),
                d.getRecurrenceRule(),
                d.getReminderLeadDays(),
                nextOccurrence,
                daysRemaining,
                isUpcomingSoon,
                d.getArchivedAt(),
                d.getCreatedAt(),
                d.getUpdatedAt()
        );
    }
}

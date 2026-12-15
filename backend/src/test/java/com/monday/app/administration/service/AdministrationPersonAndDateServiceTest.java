package com.monday.app.administration.service;

import com.monday.app.administration.dto.CreateImportantDateRequest;
import com.monday.app.administration.dto.CreatePersonRequest;
import com.monday.app.administration.dto.ImportantDateDto;
import com.monday.app.administration.dto.PersonDto;
import com.monday.app.administration.dto.UpdatePersonRequest;
import com.monday.app.administration.entity.AdministrationImportantDate;
import com.monday.app.administration.entity.AdministrationPerson;
import com.monday.app.administration.repository.AdministrationImportantDateRepository;
import com.monday.app.administration.repository.AdministrationPersonRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AdministrationPersonAndDateServiceTest {

    private AdministrationPersonRepository personRepository;
    private AdministrationImportantDateRepository dateRepository;
    private AdministrationPersonService personService;
    private AdministrationImportantDateService dateService;

    @BeforeEach
    void setUp() {
        personRepository = mock(AdministrationPersonRepository.class);
        dateRepository = mock(AdministrationImportantDateRepository.class);
        personService = new AdministrationPersonService(personRepository, dateRepository);
        dateService = new AdministrationImportantDateService(dateRepository);
    }

    @Test
    void testCreatePersonWithBirthdayAutoSyncsImportantDate() {
        LocalDate birthday = LocalDate.of(1992, 6, 14);
        CreatePersonRequest req = new CreatePersonRequest(
                "Eleanor Vance", "Spouse", birthday, "eleanor@example.com", "Notes"
        );

        when(personRepository.save(any(AdministrationPerson.class))).thenAnswer(inv -> {
            AdministrationPerson p = inv.getArgument(0);
            p.setId(UUID.randomUUID());
            return p;
        });

        PersonDto person = personService.create(req);
        assertNotNull(person);
        assertEquals("Eleanor Vance", person.displayName());

        // Verify that dateRepository.save was called for the birthday occasion
        verify(dateRepository, times(1)).save(any(AdministrationImportantDate.class));
    }

    @Test
    void testGetUpcomingOccasionsSortedByDaysRemaining() {
        UUID id1 = UUID.randomUUID();
        UUID id2 = UUID.randomUUID();

        // One occasion due in 5 days, one due in 20 days
        LocalDate today = LocalDate.now();
        AdministrationImportantDate d1 = new AdministrationImportantDate(
                id1, "Eleanor Birthday", null, today.plusDays(20), "BIRTHDAY", null,
                "ANNUAL", null, 7, null, Instant.now(), Instant.now()
        );
        AdministrationImportantDate d2 = new AdministrationImportantDate(
                id2, "Doctor Appointment Prep", null, today.plusDays(5), "PERSONAL_MILESTONE", null,
                "ONCE", null, 3, null, Instant.now(), Instant.now()
        );

        when(dateRepository.findAll(false)).thenReturn(List.of(d1, d2));

        List<ImportantDateDto> upcoming = dateService.getUpcomingOccasions(10);
        assertEquals(2, upcoming.size());
        // d2 (5 days) should be first, d1 (20 days) should be second
        assertEquals("Doctor Appointment Prep", upcoming.get(0).title());
        assertEquals("Eleanor Birthday", upcoming.get(1).title());
    }

    @Test
    void testGetOccasionsForDateMatchesAnnualAndSameDayOccasion() {
        LocalDate today = LocalDate.now();
        UUID id1 = UUID.randomUUID();
        UUID id2 = UUID.randomUUID();

        // Occasion today (annual birthday from 10 years ago)
        AdministrationImportantDate birthdayToday = new AdministrationImportantDate(
                id1, "Eleanor Birthday", null, today.minusYears(10), "BIRTHDAY", null,
                "ANNUAL", null, 7, null, Instant.now(), Instant.now()
        );
        // Occasion tomorrow
        AdministrationImportantDate milestoneTomorrow = new AdministrationImportantDate(
                id2, "Product Launch", null, today.plusDays(1), "PERSONAL_MILESTONE", null,
                "ONCE", null, 3, null, Instant.now(), Instant.now()
        );

        when(dateRepository.findAll(false)).thenReturn(List.of(birthdayToday, milestoneTomorrow));

        List<ImportantDateDto> occasionsToday = dateService.getOccasionsForDate(today);
        assertEquals(1, occasionsToday.size());
        assertEquals("Eleanor Birthday", occasionsToday.get(0).title());
        assertEquals(0, occasionsToday.get(0).daysRemaining());
    }

    @Test
    void testUpdatePersonBirthdayUpdatesExistingImportantDate() {
        UUID personId = UUID.randomUUID();
        LocalDate oldBirthday = LocalDate.of(1992, 6, 14);
        LocalDate newBirthday = LocalDate.of(1992, 8, 22);

        AdministrationPerson existing = new AdministrationPerson(
                personId, "Eleanor Vance", "Spouse", oldBirthday,
                "eleanor@example.com", "Notes", null, Instant.now(), Instant.now()
        );
        AdministrationImportantDate existingDate = new AdministrationImportantDate(
                UUID.randomUUID(), "Eleanor Vance's Birthday", "Annual birthday occasion for Eleanor Vance",
                oldBirthday, "BIRTHDAY", personId, "ANNUAL", null, 3, null, Instant.now(), Instant.now()
        );

        when(personRepository.findById(personId)).thenReturn(Optional.of(existing));
        when(personRepository.update(any(AdministrationPerson.class))).thenAnswer(inv -> inv.getArgument(0));
        when(dateRepository.findByPersonId(personId, false)).thenReturn(List.of(existingDate));
        when(dateRepository.update(any(AdministrationImportantDate.class))).thenAnswer(inv -> inv.getArgument(0));

        UpdatePersonRequest req = new UpdatePersonRequest(
                "Eleanor Smith", "Spouse", newBirthday, null, null
        );
        PersonDto updated = personService.update(personId, req);

        assertEquals("Eleanor Smith", updated.displayName());
        assertEquals(newBirthday, updated.birthday());
        assertEquals(newBirthday, existingDate.getDate());
        assertEquals("Eleanor Smith's Birthday", existingDate.getTitle());
        verify(dateRepository, times(1)).update(existingDate);
    }

    @Test
    void testUpdatePersonBirthdayCreatesImportantDateIfMissing() {
        UUID personId = UUID.randomUUID();
        LocalDate newBirthday = LocalDate.of(1990, 3, 10);

        AdministrationPerson existing = new AdministrationPerson(
                personId, "Marcus Cole", "Friend", null,
                null, null, null, Instant.now(), Instant.now()
        );

        when(personRepository.findById(personId)).thenReturn(Optional.of(existing));
        when(personRepository.update(any(AdministrationPerson.class))).thenAnswer(inv -> inv.getArgument(0));
        when(dateRepository.findByPersonId(personId, false)).thenReturn(List.of());

        UpdatePersonRequest req = new UpdatePersonRequest(
                null, null, newBirthday, null, null
        );
        PersonDto updated = personService.update(personId, req);

        assertEquals(newBirthday, updated.birthday());
        verify(dateRepository, times(1)).save(any(AdministrationImportantDate.class));
    }

    @Test
    void testCreateImportantDateWithMultiplePeopleLinksAllPeople() {
        UUID person1 = UUID.randomUUID();
        UUID person2 = UUID.randomUUID();
        UUID dateId = UUID.randomUUID();
        LocalDate anniversary = LocalDate.of(2020, 11, 22);

        CreateImportantDateRequest req = new CreateImportantDateRequest(
                "Wedding Anniversary",
                "Family celebration",
                anniversary,
                null,
                "ANNIVERSARY",
                null,
                List.of(person1, person2),
                "ANNUAL",
                null,
                7
        );

        when(dateRepository.save(any(AdministrationImportantDate.class))).thenAnswer(inv -> {
            AdministrationImportantDate d = inv.getArgument(0);
            d.setId(dateId);
            return d;
        });
        when(dateRepository.findLinkedPeopleByDateIds(List.of(dateId))).thenReturn(
                java.util.Map.of(dateId, List.of(
                        new AdministrationImportantDateRepository.LinkedPerson(person1, "Alice"),
                        new AdministrationImportantDateRepository.LinkedPerson(person2, "Bob")
                ))
        );

        ImportantDateDto created = dateService.create(req);

        assertEquals(List.of(person1, person2), created.personIds());
        assertEquals(List.of("Alice", "Bob"), created.personNames());
        assertEquals("Alice, Bob", created.personName());
        assertEquals(person1, created.personId());
        verify(dateRepository, times(1)).replaceLinkedPeople(dateId, List.of(person1, person2));
    }
}

package com.barberbooking.api.support;

import com.barberbooking.api.TestcontainersConfiguration;
import com.barberbooking.api.appointments.AppointmentRepository;
import com.barberbooking.api.catalog.Service;
import com.barberbooking.api.catalog.ServiceRepository;
import com.barberbooking.api.scheduling.ScheduleExceptionRepository;
import com.barberbooking.api.scheduling.WorkingHours;
import com.barberbooking.api.scheduling.WorkingHoursRepository;
import com.barberbooking.api.security.JwtService;
import com.barberbooking.api.security.UserPrincipal;
import com.barberbooking.api.users.BarberProfile;
import com.barberbooking.api.users.BarberProfileRepository;
import com.barberbooking.api.users.Role;
import com.barberbooking.api.users.User;
import com.barberbooking.api.users.UserRepository;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

// 1. LEVANTAMIENTO COMPLETO DE SPRING + TESTCONTAINERS + PERFIL AISLADO
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
public abstract class AbstractIntegrationTest {

    // 2. HERRAMIENTAS DE SIMULACIÓN HTTP Y REPOSITORIOS REALES
    @Autowired protected MockMvc mockMvc;
    @Autowired protected ObjectMapper objectMapper;
    @Autowired protected UserRepository userRepository;
    @Autowired protected BarberProfileRepository barberProfileRepository;
    @Autowired protected ServiceRepository serviceRepository;
    @Autowired protected WorkingHoursRepository workingHoursRepository;
    @Autowired protected ScheduleExceptionRepository scheduleExceptionRepository;
    @Autowired protected AppointmentRepository appointmentRepository;
    @Autowired protected PasswordEncoder passwordEncoder;
    @Autowired protected JwtService jwtService;

    protected static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Guayaquil");

    // 3. FÁBRICAS DE DATOS Y AUTENTICACIÓN (Helpers)
    protected User createUser(String email, Role role) {
        User user = new User();
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode("password123"));
        user.setFullName("Test " + role);
        user.setRole(role);
        return userRepository.save(user);
    }

    protected User createBarber(String email) {
        User user = createUser(email, Role.BARBER);
        BarberProfile profile = new BarberProfile();
        profile.setUser(user);
        profile.setBio("Barbero de prueba");
        barberProfileRepository.save(profile);
        return user;
    }

    protected String tokenFor(User user) {
        return jwtService.generateToken(new UserPrincipal(user));
    }

    protected String bearer(User user) {
        return "Bearer " + tokenFor(user);
    }

    // 4. TIEMPO DETERMINISTA FUTURO
    protected LocalDate nextMonday() {
        LocalDate date = LocalDate.now(BUSINESS_ZONE).plusDays(1);
        while (date.getDayOfWeek() != DayOfWeek.MONDAY) {
            date = date.plusDays(1);
        }
        return date;
    }

    protected Service seedService() {
        Service service = new Service();
        service.setName("Corte de prueba");
        service.setDurationMinutes(30);
        service.setPrice(new BigDecimal("8.00"));
        service.setActive(true);
        return serviceRepository.save(service);
    }

    protected void seedMondayHours(java.util.UUID barberId) {
        WorkingHours hours = new WorkingHours();
        hours.setBarberId(barberId);
        hours.setDayOfWeek(DayOfWeek.MONDAY);
        hours.setStartTime(LocalTime.of(9, 0));
        hours.setEndTime(LocalTime.of(13, 0));
        workingHoursRepository.save(hours);
    }

    // 5. LIMPIEZA ATÓMICA DESPUÉS DE CADA TEST (Respetando FKs)
    @AfterEach
    void cleanupTestData() {
        appointmentRepository.deleteAll();
        scheduleExceptionRepository.deleteAll();
        workingHoursRepository.deleteAll();
        barberProfileRepository.deleteAll();
        serviceRepository.deleteAll();
        userRepository.deleteAll();
    }
}
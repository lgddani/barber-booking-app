package com.barberbooking.api.appointments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.barberbooking.api.catalog.Service;
import com.barberbooking.api.support.AbstractIntegrationTest;
import com.barberbooking.api.users.Role;
import com.barberbooking.api.users.User;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

// Convención Maven: *Test corre con Surefire (mvn test), *IT corre con Failsafe (mvn verify)
class AppointmentConcurrencyIT extends AbstractIntegrationTest {

    private static final int CONCURRENT_REQUESTS = 15;
    // TEST 1: COLISIÓN TOTAL (15 clientes -> mismo barbero -> misma hora)
    @Test
    void soloUnaReservaTieneExito_cuandoVariosClientesPidenElMismoHorarioALaVez() throws Exception {
        // 1. GIVEN: 1 barbero, 1 servicio, horario de lunes y 15 clientes distintos
        User barber = createBarber("barber-race@test.dev");
        Service service = seedService();
        LocalDate monday = nextMonday();
        seedMondayHours(barber.getId());

        List<User> customers = new ArrayList<>();
        for (int i = 0; i < CONCURRENT_REQUESTS; i++) {
            customers.add(createUser("race" + i + "@test.dev", Role.CUSTOMER));
        }

        // Todos piden exactamente el mismo turno: lunes a las 09:00 AM
        String body = objectMapper.writeValueAsString(
                new AppointmentCreateRequest(barber.getId(), service.getId(), monday, LocalTime.of(9, 0))
        );

        // 2. WHEN: Disparamos las 15 peticiones HTTP simultáneamente
        List<Integer> statusCodes = fireConcurrently(customers, body);

        // 3. THEN: Exactamente 1 ganador (201) y 14 rechazados limpiamente (409)
        long created = statusCodes.stream().filter(s -> s == 201).count();
        long conflicted = statusCodes.stream().filter(s -> s == 409).count();
        assertThat(created).isEqualTo(1);
        assertThat(conflicted).isEqualTo(CONCURRENT_REQUESTS - 1);

        // 4. AUDITORÍA DIRECTA EN POSTGRESQL: La fuente de la verdad
        long confirmedInDb = appointmentRepository.findByBarberIdOrderByStartAtAsc(barber.getId()).stream()
                .filter(a -> a.getStatus() == AppointmentStatus.CONFIRMED)
                .count();
        assertThat(confirmedInDb).isEqualTo(1);
    }

    // TEST 2: CONTROL DE PARALELISMO LEGÍTIMO (5 clientes -> mismo barbero -> 5 horas distintas)
    @Test
    void variasReservasSimultaneasParaHorariosDistintos_todasTienenExito() throws Exception {
        // 1. GIVEN: 5 horarios seguidos distintos (09:00, 09:30, 10:00, 10:30, 11:00)
        User barber = createBarber("barber-race2@test.dev");
        Service service = seedService();
        LocalDate monday = nextMonday();
        seedMondayHours(barber.getId());

        List<LocalTime> times = List.of(
                LocalTime.of(9, 0), LocalTime.of(9, 30), LocalTime.of(10, 0), LocalTime.of(10, 30), LocalTime.of(11, 0)
        );
        List<User> customers = new ArrayList<>();
        for (int i = 0; i < times.size(); i++) {
            customers.add(createUser("distinct" + i + "@test.dev", Role.CUSTOMER));
        }
        List<String> bodies = new ArrayList<>();
        for (LocalTime time : times) {
            bodies.add(objectMapper.writeValueAsString(
                    new AppointmentCreateRequest(barber.getId(), service.getId(), monday, time)
            ));
        }

        // 2. WHEN: Disparamos las 5 reservas distintas en el mismo instante
        List<Integer> statusCodes = fireConcurrentlyWithDistinctBodies(customers, bodies);

        // 3. THEN: Las 5 deben pasar sin estorbarse entre sí (todas 201 Created)
        assertThat(statusCodes).allMatch(status -> status == 201);
    }

    private List<Integer> fireConcurrently(List<User> customers, String sameBody) throws Exception {
        List<String> bodies = new ArrayList<>();
        for (int i = 0; i < customers.size(); i++) {
            bodies.add(sameBody);
        }
        return fireConcurrentlyWithDistinctBodies(customers, bodies);
    }

    private List<Integer> fireConcurrentlyWithDistinctBodies(List<User> customers, List<String> bodies) throws Exception {
        int n = customers.size();
        ExecutorService pool = Executors.newFixedThreadPool(n);
        CountDownLatch readyLatch = new CountDownLatch(n);
        CountDownLatch startLatch = new CountDownLatch(1);
        List<Future<Integer>> futures = new ArrayList<>();

        for (int i = 0; i < n; i++) {
            User customer = customers.get(i);
            String body = bodies.get(i);
            futures.add(pool.submit(() -> {
                readyLatch.countDown(); // 1. "Ya estoy en la línea de salida"
                startLatch.await();     // 2. "Espero el disparo de salida"
                MvcResult result = mockMvc.perform(post("/api/v1/appointments")
                                .header("Authorization", bearer(customer))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                        .andReturn();
                return result.getResponse().getStatus();
            }));
        }

        readyLatch.await(10, TimeUnit.SECONDS); // El árbitro espera a los 15 corredores
        startLatch.countDown();                 // PUUUM!! Disparo de salida simultáneo

        List<Integer> statusCodes = new ArrayList<>();
        for (Future<Integer> future : futures) {
            statusCodes.add(future.get(15, TimeUnit.SECONDS));
        }
        pool.shutdown();
        return statusCodes;
    }
}
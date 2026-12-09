package com.utp.horario.infrastructure.external;

import com.utp.horario.domain.model.ClassSession;
import com.utp.horario.domain.model.ModalityType;
import com.utp.horario.domain.model.ScheduleInterval;
import com.utp.horario.support.FakeHttpClient;
import com.utp.horario.support.TestTokens;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.http.HttpRequest;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Regresión Semana 18 (2026-12-07): en la última semana lectiva scheduleByDate viene vacío
 * y las únicas sesiones son los exámenes finales de Exams.scheduleV2, tal como los muestra
 * la UI oficial de portal.utp.edu.pe/calendario. Sin este feed el horario salía sin clases.
 */
class UtpPortalGatewayAdapterFinalExamsTest {

    private static final String TOKEN = TestTokens.validFor("U23307609");
    private static final String LIVE_SECTION = "9fc26189-8030-5263-a048-96a2290effa4";

    private static final String DASHBOARD = """
            {"data":[
              {"sectionId":"9fc26189-8030-5263-a048-96a2290effa4",
               "courseCode":"100000S74T","classNumber":"20731",
               "sectionCode":"2263100000S74T20731",
               "name":"GESTIÓN DEL SERVICIO TI","modality":"R"},
              {"sectionId":"83a80520-fc23-54ca-aa94-471582761354",
               "courseCode":"100000S73C","classNumber":"45104",
               "sectionCode":"2263100000S73C45104",
               "name":"SERVICIOS CLOUD","modality":"P"}
            ]}
            """;

    private static final String FAKE_ACADEMIC_PERIODS =
            "[{\"id\":\"2263\",\"code\":\"2263\",\"name\":\"2026 - Ciclo 2 Agosto\",\"isCurrent\":true,\"startDate\":\"2026-08-10\",\"endDate\":\"2026-12-13\"}]";

    private static final String EMPTY_SCHEDULE_WEEKS = """
            {"data":{"scheduleByDate":{"dates":[
              {"date":"2026-12-07","items":[]},{"date":"2026-12-08","items":[]},
              {"date":"2026-12-09","items":[]},{"date":"2026-12-10","items":[]},
              {"date":"2026-12-11","items":[]},{"date":"2026-12-12","items":[]},
              {"date":"2026-12-13","items":[]}]}}}
            """;

    private static final String BUILDINGS = """
            {"data":{"buildings":[
              {"id":"UTP_71","description":"Lima Sur","address":"Av. Colonial"},
              {"id":"SL02","description":"Torre Arequipa","address":"Arequipa"}
            ]}}
            """;

    // Tiempos naive UTC (hora-pared Lima codificada como UTC), igual que el payload real:
    // Gestión lun 07-dic 18:30-20:00, Servicios jue 10-dic 18:30-20:00.
    private static final String EXAMS = """
            {"data":{"exam":{"scheduleV2":[
              {"name":"GESTIÓN DEL SERVICIO TI","desc":"Examen Final",
               "date":1796601600000,"startTime":1796668200000,"endTime":1796673600000,
               "address":"SL08 - Lima Sur","room":"AV002","building":"UTP_71","classNbr":"20731",
               "link":"https://utpvirtual.zoom.us/j/84091504799","typeMod":"R",
               "roomInformation":{"building":"AV","type":"AULA VIRTUAL","floor":"0"}},
              {"name":"SERVICIOS CLOUD","desc":"Examen Final",
               "date":1796860800000,"startTime":1796927400000,"endTime":1796932800000,
               "address":"SL02 - Torre Arequipa","room":"A0605","building":"SL02","classNbr":"45104",
               "link":null,"typeMod":"P",
               "roomInformation":{"building":"A","type":"AULA TEÓRICA","floor":"06"}}
            ]}}}
            """;

    private static String bodyOf(HttpRequest request) throws InterruptedException {
        StringBuilder sb = new StringBuilder();
        CountDownLatch latch = new CountDownLatch(1);
        request.bodyPublisher().ifPresent(publisher -> publisher.subscribe(new Flow.Subscriber<ByteBuffer>() {
            @Override
            public void onSubscribe(Flow.Subscription subscription) {
                subscription.request(Long.MAX_VALUE);
            }

            @Override
            public void onNext(ByteBuffer item) {
                byte[] bytes = new byte[item.remaining()];
                item.get(bytes);
                sb.append(StandardCharsets.UTF_8.decode(ByteBuffer.wrap(bytes)));
            }

            @Override
            public void onError(Throwable throwable) {
                latch.countDown();
            }

            @Override
            public void onComplete() {
                latch.countDown();
            }
        }));
        latch.await(5, TimeUnit.SECONDS);
        return sb.toString();
    }

    private FakeHttpClient clientRoutingByOperation() {
        return new FakeHttpClient(request -> {
            String uri = request.uri().toString();
            if (uri.contains("/dashboard-courses")) {
                return new FakeHttpClient.Response(200, DASHBOARD);
            }
            if (uri.contains("/academicperiods")) {
                return new FakeHttpClient.Response(200, FAKE_ACADEMIC_PERIODS);
            }
            if (uri.contains("/graphql")) {
                String body = bodyOf(request);
                if (body.contains("\"Exams\"")) {
                    return new FakeHttpClient.Response(200, EXAMS);
                }
                if (body.contains("getBuildings")) {
                    return new FakeHttpClient.Response(200, BUILDINGS);
                }
                return new FakeHttpClient.Response(200, EMPTY_SCHEDULE_WEEKS);
            }
            return new FakeHttpClient.Response(200, "{}");
        });
    }

    @Test
    @DisplayName("Semana 18 vacía en scheduleByDate: los exámenes finales de scheduleV2 aparecen como sesiones")
    void finalExamsCompleteTheEmptyLastWeek() {
        UtpPortalGatewayAdapter adapter = new UtpPortalGatewayAdapter(clientRoutingByOperation());

        ScheduleInterval interval = adapter.fetchSchedule(TOKEN, "2263");

        assertNotNull(interval);
        assertEquals(2, interval.getClasses().size(),
                "Sin clases regulares en Semana 18, solo deben venir los 2 exámenes finales (sin duplicar)");

        ClassSession gestion = interval.getClasses().stream()
                .filter(c -> "GESTIÓN DEL SERVICIO TI".equals(c.getCourseName())).findFirst().orElseThrow();
        assertEquals("100000S74T", gestion.getCourseCode());
        assertEquals("20731", gestion.getSection());
        assertEquals(LIVE_SECTION, gestion.getSectionId());
        assertEquals(ModalityType.REMOTE_LIVE, gestion.getModalityType());
        // Hora-pared Lima: el payload naive 18:30Z debe quedar 18:30, NO 13:30 (UTC-5).
        assertEquals(java.time.LocalDateTime.of(2026, 12, 7, 18, 30), gestion.getStartAt());
        assertEquals(java.time.LocalDateTime.of(2026, 12, 7, 20, 0), gestion.getFinishAt());
        assertEquals("https://utpvirtual.zoom.us/j/84091504799", gestion.getZoomLink());
        assertEquals("AV002", gestion.getClassroom());
        assertEquals("Lima Sur", gestion.getBuilding());
        assertNull(gestion.getId(), "scheduleV2 no entrega id oficial: nunca se fabrica uno");

        ClassSession cloud = interval.getClasses().stream()
                .filter(c -> "SERVICIOS CLOUD".equals(c.getCourseName())).findFirst().orElseThrow();
        assertEquals("100000S73C", cloud.getCourseCode());
        assertEquals(ModalityType.PRESENCIAL, cloud.getModalityType());
        assertEquals(java.time.LocalDateTime.of(2026, 12, 10, 18, 30), cloud.getStartAt());
        assertEquals("Torre Arequipa", cloud.getBuilding());
        assertNull(cloud.getZoomLink());

        assertEquals("COMPLETE", interval.getEnrichmentStatus(),
                "Edificios resueltos y sin rechazos: el horario con exámenes es COMPLETE");
    }

    @Test
    @DisplayName("Periodo vigente como LATEST_PERIOD: nunca caer al contenedor PRED 1900-2100")
    void latestPeriodTypeIsRecognizedAsCurrent() {
        // Payload real de PAO (2026-12-08): el ciclo 2263 llega como LATEST_PERIOD y el
        // ÚNICO CURRENT_PERIOD es el contenedor transversal PRED (1900-2100). Sin reconocer
        // LATEST_PERIOD, la resolución caía a PRED y el loop semanal explotaba a ~10.000.
        String periods = """
                {"data":{"academicPeriods":[
                  {"id":"cd9740d6-172d-52d6-8884-75548942072c","period":"9999","code":"9999PRED000",
                   "type":"CURRENT_PERIOD","acadCareer":"PRED","name":"Período Predeterminado",
                   "start":"1900-01-01","end":"2100-12-31"},
                  {"id":"95fdb1ee-1b96-5f61-ab7e-6149c896f891","period":"2263","code":"2263PREG001",
                   "type":"LATEST_PERIOD","acadCareer":"PREG","name":"2026 - Ciclo 2 Agosto PREG (001)",
                   "start":"2026-08-10","end":"2026-12-08"}
                ]}}
                """;
        UtpPortalGatewayAdapter adapter = new UtpPortalGatewayAdapter(
                new FakeHttpClient(request -> new FakeHttpClient.Response(200, periods)));

        var resolved = adapter.resolveCurrentAcademicPeriod(TOKEN);

        assertEquals("2263", resolved.code());
        assertEquals(java.time.LocalDate.of(2026, 12, 8), resolved.endDate());
        assertEquals(18, resolved.totalWeeks());
    }
}

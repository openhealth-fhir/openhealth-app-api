package us.myong.openhealth.emr

import com.google.protobuf.ByteString
import java.io.File
import java.time.Instant
import java.util.concurrent.TimeUnit
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.context.annotation.Bean
import org.springframework.security.oauth2.jwt.*
import org.springframework.test.context.jdbc.Sql
import us.myong.openhealth.clinic.v1.*
import us.myong.openhealth.api.integration.application.command.ClinicalFeeds
import us.myong.openhealth.api.OpenHealthApplication
import us.myong.openhealth.api.fhir.application.command.LegacyFeeds

@SpringBootTest(classes = [OpenHealthApplication::class, ClinicWebTest.Auth::class],
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = [
        "emr.grpc-port=0", "emr.key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "spring.datasource.url=jdbc:h2:mem:clinic;MODE=PostgreSQL",
        "spring.security.oauth2.resourceserver.jwt.issuer-uri=https://issuer.invalid",
        "spring.security.oauth2.resourceserver.jwt.audiences=emr"
    ])
@Sql(scripts = ["/schema.sql","/desk.sql"], executionPhase = Sql.ExecutionPhase.BEFORE_TEST_CLASS)
class ClinicWebTest {
    companion object {
        private val archive = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/archive/studies") { exchange ->
                exchange.use {
                    val upload = it.requestMethod == "POST"
                    val binary = it.requestURI.path.endsWith("/instances/1.2.3")
                    val valid = it.requestHeaders.getFirst("Authorization") == "Bearer staff" &&
                        (if (upload) it.requestBody.readBytes().decodeToString().contains("fixture-file")
                        else binary || it.requestURI.query == "limit=4&StudyInstanceUID=1.2" ||
                            it.requestURI.path.endsWith("/series") || it.requestURI.path.endsWith("/instances"))
                    val bytes = if (binary) ByteArray(128) + "DICM".toByteArray() else "[{}]".toByteArray()
                    it.responseHeaders.set("Content-Type", if (binary) "application/dicom" else "application/dicom+json")
                    it.sendResponseHeaders(if (valid) 200 else 400, bytes.size.toLong())
                    it.responseBody.write(bytes)
                }
            }
            start()
        }

        @JvmStatic @org.springframework.test.context.DynamicPropertySource
        fun configure(registry: org.springframework.test.context.DynamicPropertyRegistry) {
            registry.add("openhealth.pacs.url") { "http://127.0.0.1:${archive.address.port}/archive" }
        }

        @JvmStatic @org.junit.jupiter.api.AfterAll
        fun shutdown() = archive.stop(0)
    }

    @TestConfiguration
    class Auth {
        @Bean fun decoder() = JwtDecoder { token ->
            Jwt.withTokenValue(token).header("alg", "test").subject(token)
                .expiresAt(Instant.now().plusSeconds(120)).claim("emr_patients", listOf("p1"))
                .claim("emr_self_patient", "p1").claim("emr_facilities", listOf("f"))
                .claim("emr_assignees", listOf("staff")).claim("emr_departments", listOf("d"))
                .claim("fhir_patients", if (token == "limited") listOf("p1") else listOf("p1", "p2"))
                .claim("measurement_members", mapOf("family" to "p1", "other" to "p2"))
                .claim("scope", when (token) {
                    "r4" -> "fhir.read fhir.write fhir.directory.write measurements.read measurements.write"
                    "registrar" -> "fhir.read fhir.write fhir.register"
                    "limited" -> "fhir.read"
                    "self" -> "emr.self.read emr.self.write"
                    "reader" -> "emr.read"
                    else -> "emr.read emr.write emr.report.sign emr.pacs.read emr.pacs.write emr.followups.read emr.queue.read"
                }).build()
        }
    }

    @LocalServerPort var port = 0
    @Autowired lateinit var feeds: ClinicalFeeds

    @Autowired lateinit var legacy: LegacyFeeds

    @Test fun webClient() {
        legacy.collection("p1", "fixture", Instant.now(), null, "started", 0, null, emptyMap())
        legacy.terminology("diagnosis", "XYZ", Instant.now().plusSeconds(120), mapOf("nameKor" to "fixture"))
        legacy.terminology("medication", "XYZ", Instant.now().plusSeconds(120), mapOf("name" to "fixture"))
        val start = "2026-01-01T00:00:00Z"
        val end = "2026-01-01T01:00:00Z"
        val frame = Frame.newBuilder().setSopUid("1.2.3").setSeriesUid("1.2").setFrameNumber(1).build()
        feeds.study(StudyDetail.newBuilder().setStudy(Study.newBuilder().setPatientId("p1")
            .setStudyUid("1").setPerformedAt(start)).addKeyImages(frame).build())
        feeds.frame(FramePreview.newBuilder().setIdentity(FramePreviewQuery.newBuilder().setPatientId("p1")
            .setStudyUid("1").setFrame(frame)).setFrameCount(1).setWidth(1).setHeight(1)
            .setGridFingerprint("grid").setGray8(ByteString.copyFrom(byteArrayOf(45))).build())
        feeds.screening(ScreeningResult.newBuilder().setIdentity(ScreeningQuery.newBuilder()
            .setPatientId("p1").setScreeningId("screen").setVersion(1)).setScreeningDate("2026-01-01").build())
        feeds.queue(ReceptionPage.newBuilder().setFacilityId("f").setServiceDate("2026-01-01")
            .addTickets(ReceptionTicket.newBuilder().setFacilityId("f").setServiceDate("2026-01-01")
                .setDepartment("d").setStage(ReceptionTicket.Stage.WAITING).setTicketNumber(1).setCheckedInAt(start)).build())
        feeds.appointment(MyAppointment.newBuilder().setPatientId("p1").setAppointmentId("visit").setVersion(1)
            .setStartsAt(start).setEndsAt(end).setClinic("clinic").setService("service")
            .setState(MyAppointment.State.COMPLETED).setCanRequestConfirmation(true).build())
        feeds.offers("self", Instant.now().plusSeconds(90), MyAppointments.newBuilder().setPatientId("p1")
            .addOffers(MyBookingOffer.newBuilder().setPatientId("p1").setOfferId("offer").setAction(MyBookingOffer.Action.BOOK)
                .setSlotId("slot").setSlotVersion(1).setClinic("clinic").setService("service")
                .setStartsAt(start).setEndsAt(end)).build())
        val root = File(System.getProperty("api.root"))
        val process = ProcessBuilder("node", "src/test/web/clinic.cjs", port.toString())
            .directory(root).redirectErrorStream(true).start()
        if (!process.waitFor(150, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            fail<Unit>("Web test timed out")
        }
        assertEquals(0, process.exitValue(), process.inputStream.bufferedReader().readText().take(2000))
    }
}

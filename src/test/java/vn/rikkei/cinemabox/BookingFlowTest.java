package vn.rikkei.cinemabox;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import vn.rikkei.cinemabox.booking.BookingResponse;
import vn.rikkei.cinemabox.booking.CreateBookingRequest;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Sql(scripts = {"/schema.sql", "/data.sql"}, executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class BookingFlowTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void datVeThanhCong_khachStandardVaGoldGiam15PhanTram() throws Exception {
        // Khách 2 (STANDARD), suất 9 (price = 80000, available_seats = 100), qty = 2 -> 160000
        String standardBody = """
                { "customerId": 2, "showtimeId": 9, "quantity": 2 }
                """;
        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(standardBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(16))
                .andExpect(jsonPath("$.customerId").value(2))
                .andExpect(jsonPath("$.showtimeId").value(9))
                .andExpect(jsonPath("$.quantity").value(2))
                .andExpect(jsonPath("$.totalAmount").value(160000))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.paymentRef").value(startsWith("PAY-")))
                .andExpect(jsonPath("$.createdAt").isNotEmpty());

        Integer seatsAfterStandard = jdbc.queryForObject(
                "SELECT available_seats FROM showtimes WHERE id = 9", Integer.class);
        assertEquals(98, seatsAfterStandard);

        // Khách 1 (GOLD), suất 3 (price = 75000, available_seats = 42), qty = 1 -> 75000 * 85 / 100 = 63750
        String goldBody = """
                { "customerId": 1, "showtimeId": 3, "quantity": 1 }
                """;
        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(goldBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.totalAmount").value(63750))
                .andExpect(jsonPath("$.status").value("CONFIRMED"));

        Integer seatsAfterGold = jdbc.queryForObject(
                "SELECT available_seats FROM showtimes WHERE id = 3", Integer.class);
        assertEquals(41, seatsAfterGold);
    }

    @Test
    void datVeDungBangSoGheVaVuotSoGhe() throws Exception {
        // Suất 7 có available_seats = 8, price = 90000. Đặt 9 vé bị lỗi validation (> 8).
        // Đặt 6 vé trước -> còn 2, sau đó đặt 3 vé -> 409 NOT_ENOUGH_SEATS, rồi đặt đúng 2 vé -> 201 và còn 0 ghế.
        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "customerId": 2, "showtimeId": 7, "quantity": 6 }
                                """))
                .andExpect(status().isCreated());

        Integer countBeforeFail = jdbc.queryForObject("SELECT COUNT(*) FROM bookings", Integer.class);

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "customerId": 2, "showtimeId": 7, "quantity": 3 }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("NOT_ENOUGH_SEATS"));

        assertEquals(2, jdbc.queryForObject("SELECT available_seats FROM showtimes WHERE id = 7", Integer.class));
        assertEquals(countBeforeFail, jdbc.queryForObject("SELECT COUNT(*) FROM bookings", Integer.class));

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "customerId": 2, "showtimeId": 7, "quantity": 2 }
                                """))
                .andExpect(status().isCreated());

        assertEquals(0, jdbc.queryForObject("SELECT available_seats FROM showtimes WHERE id = 7", Integer.class));
    }

    @Test
    void datVeDuLieuSaiVaKhongTonTai() throws Exception {
        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "customerId": null, "showtimeId": 1, "quantity": 9 }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details[*].field", containsInAnyOrder("customerId", "quantity")));

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "customerId": 9999, "showtimeId": 1, "quantity": 1 }
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "customerId": 2, "showtimeId": 9999, "quantity": 1 }
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));
    }

    @Test
    void thanhToanBiTuChoi_tra402VaHoanTacDuLieu() throws Exception {
        // Suất 14: price = 250000, available_seats = 40. Đặt 5 vé -> 1.250.000 > 1.000.000 -> cổng thanh toán từ chối.
        Integer bookingsBefore = jdbc.queryForObject("SELECT COUNT(*) FROM bookings", Integer.class);

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "customerId": 2, "showtimeId": 14, "quantity": 5 }
                                """))
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.status").value(402))
                .andExpect(jsonPath("$.error").value("PAYMENT_FAILED"));

        Integer seatsAfter = jdbc.queryForObject("SELECT available_seats FROM showtimes WHERE id = 14", Integer.class);
        Integer bookingsAfter = jdbc.queryForObject("SELECT COUNT(*) FROM bookings", Integer.class);
        assertEquals(40, seatsAfter);
        assertEquals(bookingsBefore, bookingsAfter);
    }

    @Test
    void huyVeConfirmed_traLaiGheVaChanHuyLanHai() throws Exception {
        // Vé 1: CONFIRMED, showtime 1, quantity = 2. Showtime 1 đang có available_seats = 35.
        mvc.perform(post("/api/bookings/1/cancel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.quantity").value(2));

        assertEquals(37, jdbc.queryForObject("SELECT available_seats FROM showtimes WHERE id = 1", Integer.class));

        // Hủy lại vé đã CANCELLED -> 409 INVALID_STATE
        mvc.perform(post("/api/bookings/1/cancel"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("INVALID_STATE"));

        // Vé không tồn tại -> 404 NOT_FOUND
        mvc.perform(post("/api/bookings/9999/cancel"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));
    }

    @Test
    void rangBuocDb_chanSoGheAm() {
        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("UPDATE showtimes SET available_seats = -1 WHERE id = 1"));
    }

    @Test
    void datVeDongThoiMotSuat_banDungSoGheKhongVuotKhongTuChoiNham() throws Exception {
        // Suất 7 có 8 ghế, giá 90.000. Chạy 16 luồng cùng lúc, mỗi luồng đặt 1 vé (90.000 <= 1.000.000).
        int totalThreads = 16;
        List<ResponseEntity<String>> responses = runConcurrentBookings(
                Collections.nCopies(totalThreads, new CreateBookingRequest(2L, 7L, 1)));

        long createdCount = responses.stream().filter(r -> r.getStatusCode() == HttpStatus.CREATED).count();
        long notEnoughCount = responses.stream().filter(r -> r.getStatusCode() == HttpStatus.CONFLICT).count();

        assertEquals(8, createdCount);
        assertEquals(8, notEnoughCount);
        assertEquals(0, jdbc.queryForObject("SELECT available_seats FROM showtimes WHERE id = 7", Integer.class));

        Integer confirmedTickets = jdbc.queryForObject(
                "SELECT COALESCE(SUM(quantity), 0) FROM bookings WHERE showtime_id = 7 AND status = 'CONFIRMED' AND id > 15",
                Integer.class);
        assertEquals(8, confirmedTickets);

        Integer missingPaymentRef = jdbc.queryForObject(
                "SELECT COUNT(*) FROM bookings WHERE status = 'CONFIRMED' AND payment_ref IS NULL",
                Integer.class);
        assertEquals(0, missingPaymentRef);
    }

    @Test
    void datVeDongThoiHaiSuat_khongSuatNaoBanVuot() throws Exception {
        // Suất 7: 8 ghế (12 luồng x 1 vé -> bán 8, còn 0).
        // Suất 13: 19 ghế, giá 85.000 (12 luồng x 2 vé -> bán 9 lượt = 18 vé, còn 1 ghế).
        List<CreateBookingRequest> requests = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            requests.add(new CreateBookingRequest(2L, 7L, 1));
            requests.add(new CreateBookingRequest(2L, 13L, 2));
        }

        List<ResponseEntity<String>> responses = runConcurrentBookings(requests);
        long createdCount = responses.stream().filter(r -> r.getStatusCode() == HttpStatus.CREATED).count();
        assertEquals(17, createdCount);

        assertEquals(0, jdbc.queryForObject("SELECT available_seats FROM showtimes WHERE id = 7", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT available_seats FROM showtimes WHERE id = 13", Integer.class));
        assertEquals(8, jdbc.queryForObject(
                "SELECT SUM(quantity) FROM bookings WHERE showtime_id = 7 AND status = 'CONFIRMED' AND id > 15",
                Integer.class));
        assertEquals(18, jdbc.queryForObject(
                "SELECT SUM(quantity) FROM bookings WHERE showtime_id = 13 AND status = 'CONFIRMED' AND id > 15",
                Integer.class));
    }

    @Test
    void datVeDongThoiLanThanhToanLoi_maTraVeVaDuLieuDung() throws Exception {
        // Suất 14: 40 ghế, giá 250.000.
        // 5 luồng đặt 4 vé (1.000.000 -> hợp lệ, thành công) + 5 luồng đặt 5 vé (1.250.000 -> 402 PAYMENT_FAILED).
        List<CreateBookingRequest> requests = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            requests.add(new CreateBookingRequest(2L, 14L, 4));
            requests.add(new CreateBookingRequest(2L, 14L, 5));
        }

        List<ResponseEntity<String>> responses = runConcurrentBookings(requests);
        long createdCount = responses.stream().filter(r -> r.getStatusCode() == HttpStatus.CREATED).count();
        long paymentFailedCount = responses.stream()
                .filter(r -> r.getStatusCode() == HttpStatus.PAYMENT_REQUIRED)
                .count();

        assertEquals(5, createdCount);
        assertEquals(5, paymentFailedCount);
        assertEquals(20, jdbc.queryForObject("SELECT available_seats FROM showtimes WHERE id = 14", Integer.class));
        assertEquals(20, jdbc.queryForObject(
                "SELECT SUM(quantity) FROM bookings WHERE showtime_id = 14 AND status = 'CONFIRMED' AND id > 15",
                Integer.class));
    }

    private List<ResponseEntity<String>> runConcurrentBookings(List<CreateBookingRequest> requests) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(requests.size());
        CountDownLatch ready = new CountDownLatch(requests.size());
        CountDownLatch start = new CountDownLatch(1);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);

        List<Future<ResponseEntity<String>>> futures = new ArrayList<>();
        for (CreateBookingRequest req : requests) {
            Callable<ResponseEntity<String>> task = () -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return restTemplate.postForEntity("/api/bookings", new HttpEntity<>(req, headers), String.class);
            };
            futures.add(pool.submit(task));
        }

        assertTrue(ready.await(5, TimeUnit.SECONDS));
        start.countDown();

        List<ResponseEntity<String>> results = new ArrayList<>();
        for (Future<ResponseEntity<String>> f : futures) {
            ResponseEntity<String> res = f.get(15, TimeUnit.SECONDS);
            assertNotNull(res);
            results.add(res);
        }
        pool.shutdown();
        assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS));
        return results;
    }

    // Tham chiếu để đảm bảo DTO BookingResponse được dùng kiểm tra biên dịch/deserialize
    @Test
    void kiemTraDeserializeBookingResponse() {
        CreateBookingRequest req = new CreateBookingRequest(2L, 9L, 1);
        ResponseEntity<BookingResponse> res = restTemplate.postForEntity("/api/bookings", req, BookingResponse.class);
        assertEquals(HttpStatus.CREATED, res.getStatusCode());
        assertNotNull(res.getBody());
        assertEquals("CONFIRMED", res.getBody().status());
        assertTrue(res.getBody().paymentRef().startsWith("PAY-"));
    }
}

package vn.rikkei.cinemabox;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Kiểm chứng trực tiếp các tệp SQL Pha 1 trên H2 chế độ MySQL với schema.sql và data.sql.
 */
class SqlVerificationTest {

    private Connection conn;

    @BeforeEach
    void setUp() throws Exception {
        conn = DriverManager.getConnection("jdbc:h2:mem:sqlcheck_" + System.nanoTime() + ";MODE=MySQL", "sa", "");
        executeScript(Path.of("src/main/resources/schema.sql"));
        executeScript(Path.of("src/main/resources/data.sql"));
    }

    private void executeScript(Path path) throws Exception {
        String sql = stripComments(Files.readString(path, StandardCharsets.UTF_8));
        try (Statement st = conn.createStatement()) {
            for (String stmt : sql.split(";")) {
                String trimmed = stmt.trim();
                if (!trimmed.isEmpty()) {
                    st.execute(trimmed);
                }
            }
        }
    }

    private List<Map<String, Object>> runSingleSelect(Path path) throws Exception {
        String raw = Files.readString(path, StandardCharsets.UTF_8);
        String sql = stripComments(raw).trim();
        assertTrue(sql.endsWith(";"), path + " phải kết thúc bằng dấu ;");
        String singleStmt = sql.substring(0, sql.length() - 1).trim();
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(singleStmt)) {
            ResultSetMetaData meta = rs.getMetaData();
            List<Map<String, Object>> rows = new ArrayList<>();
            while (rs.next()) {
                Map<String, Object> row = new LinkedHashMap<>();
                for (int i = 1; i <= meta.getColumnCount(); i++) {
                    row.put(meta.getColumnLabel(i).toLowerCase(), rs.getObject(i));
                }
                rows.add(row);
            }
            return rows;
        }
    }

    private static String stripComments(String sql) {
        StringBuilder sb = new StringBuilder();
        for (String line : sql.split("\\R")) {
            String trimmed = line.trim();
            if (!trimmed.startsWith("--")) {
                sb.append(line).append('\n');
            }
        }
        return sb.toString();
    }

    @Test
    void i1PhimDai() throws Exception {
        List<Map<String, Object>> rows = runSingleSelect(Path.of("sql/intern/i1_phim_dai.sql"));
        assertEquals(3, rows.size());
        assertEquals(List.of("title", "genre", "duration_min"), List.copyOf(rows.get(0).keySet()));
        assertEquals("Lời Hứa Năm Ấy", rows.get(0).get("title"));
        assertEquals(115, ((Number) rows.get(0).get("duration_min")).intValue());
        assertEquals("Ba Chàng Ngốc Ở Đà Lạt", rows.get(1).get("title"));
        assertEquals("Nụ Cười Mùa Thu", rows.get(2).get("title"));
    }

    @Test
    void i2SuatTheoGia() throws Exception {
        List<Map<String, Object>> rows = runSingleSelect(Path.of("sql/intern/i2_suat_theo_gia.sql"));
        assertEquals(3, rows.size());
        assertEquals(List.of("title", "room_name", "start_time", "price"), List.copyOf(rows.get(0).keySet()));
        assertEquals("Cuộc Đua Cuối Cùng", rows.get(0).get("title"));
        assertEquals("Phòng 1", rows.get(0).get("room_name"));
        assertEquals(110000L, ((Number) rows.get(0).get("price")).longValue());
        assertEquals("Hành Tinh Cát Đỏ", rows.get(1).get("title"));
        assertEquals("Ngôi Nhà Trong Sương", rows.get(2).get("title"));
    }

    @Test
    void i3VeDaHuy() throws Exception {
        List<Map<String, Object>> rows = runSingleSelect(Path.of("sql/intern/i3_ve_da_huy.sql"));
        assertEquals(2, rows.size());
        assertEquals(List.of("booking_id", "full_name", "email", "title", "created_at"),
                List.copyOf(rows.get(0).keySet()));
        assertEquals(8L, ((Number) rows.get(0).get("booking_id")).longValue());
        assertEquals("Phạm Thu Dung", rows.get(0).get("full_name"));
        assertEquals(3L, ((Number) rows.get(1).get("booking_id")).longValue());
    }

    @Test
    void f1PromotionsConstraints() throws Exception {
        executeScript(Path.of("sql/fresher/f1_promotions.sql"));
        try (Statement st = conn.createStatement()) {
            // Hợp lệ: movie_id NULL, valid_to = valid_from, discount_percent = 1 và 50, created_at mặc định
            st.executeUpdate("INSERT INTO promotions (code, discount_percent, movie_id, valid_from, valid_to) "
                    + "VALUES ('ALL10', 1, NULL, '2026-12-01', '2026-12-01')");
            st.executeUpdate("INSERT INTO promotions (code, discount_percent, movie_id, valid_from, valid_to) "
                    + "VALUES ('MOV50', 50, 1, '2026-12-01', '2026-12-10')");

            try (ResultSet rs = st.executeQuery("SELECT id, created_at FROM promotions WHERE code = 'ALL10'")) {
                assertTrue(rs.next());
                assertEquals(1L, rs.getLong("id"));
                assertNotNull(rs.getTimestamp("created_at"));
            }

            // Chặn trùng code
            assertThrows(SQLException.class, () -> st.executeUpdate(
                    "INSERT INTO promotions (code, discount_percent, movie_id, valid_from, valid_to) "
                            + "VALUES ('ALL10', 10, NULL, '2026-12-01', '2026-12-05')"));

            // Chặn movie_id không tồn tại
            assertThrows(SQLException.class, () -> st.executeUpdate(
                    "INSERT INTO promotions (code, discount_percent, movie_id, valid_from, valid_to) "
                            + "VALUES ('BADMOV', 10, 9999, '2026-12-01', '2026-12-05')"));

            // Chặn discount_percent ngoài 1..50
            assertThrows(SQLException.class, () -> st.executeUpdate(
                    "INSERT INTO promotions (code, discount_percent, movie_id, valid_from, valid_to) "
                            + "VALUES ('DISC0', 0, NULL, '2026-12-01', '2026-12-05')"));
            assertThrows(SQLException.class, () -> st.executeUpdate(
                    "INSERT INTO promotions (code, discount_percent, movie_id, valid_from, valid_to) "
                            + "VALUES ('DISC51', 51, NULL, '2026-12-01', '2026-12-05')"));

            // Chặn valid_to < valid_from
            assertThrows(SQLException.class, () -> st.executeUpdate(
                    "INSERT INTO promotions (code, discount_percent, movie_id, valid_from, valid_to) "
                            + "VALUES ('BADDATE', 10, NULL, '2026-12-05', '2026-12-01')"));

            // Chặn NULL ở cột bắt buộc & code > 20 ký tự
            assertThrows(SQLException.class, () -> st.executeUpdate(
                    "INSERT INTO promotions (code, discount_percent, movie_id, valid_from, valid_to) "
                            + "VALUES (NULL, 10, NULL, '2026-12-01', '2026-12-05')"));
            assertThrows(SQLException.class, () -> st.executeUpdate(
                    "INSERT INTO promotions (code, discount_percent, movie_id, valid_from, valid_to) "
                            + "VALUES ('123456789012345678901', 10, NULL, '2026-12-01', '2026-12-05')"));
        }
    }

    @Test
    void f2DoanhThuTheoPhong() throws Exception {
        try (Statement st = conn.createStatement()) {
            // Thêm một phòng chưa có suất chiếu nào để kiểm tra LEFT JOIN và doanh_thu = 0
            st.executeUpdate("INSERT INTO rooms (name, total_seats) VALUES ('Phòng Trống', 50)");
        }
        List<Map<String, Object>> rows = runSingleSelect(Path.of("sql/fresher/f2_doanh_thu_theo_phong.sql"));
        assertEquals(5, rows.size());
        assertEquals(List.of("room_name", "so_suat", "doanh_thu"), List.copyOf(rows.get(0).keySet()));
        assertEquals("Phòng IMAX", rows.get(0).get("room_name"));
        assertEquals(4L, ((Number) rows.get(0).get("so_suat")).longValue());
        assertEquals(1254000L, ((Number) rows.get(0).get("doanh_thu")).longValue());
        assertEquals("Phòng 1", rows.get(1).get("room_name"));
        assertEquals(1090000L, ((Number) rows.get(1).get("doanh_thu")).longValue());

        assertEquals("Phòng Trống", rows.get(4).get("room_name"));
        assertEquals(0L, ((Number) rows.get(4).get("so_suat")).longValue());
        assertEquals(0L, ((Number) rows.get(4).get("doanh_thu")).longValue());
    }

    @Test
    void f3PhimBanChay() throws Exception {
        List<Map<String, Object>> rows = runSingleSelect(Path.of("sql/fresher/f3_phim_ban_chay.sql"));
        assertEquals(3, rows.size());
        assertEquals(List.of("title", "so_luot_dat", "tong_ve"), List.copyOf(rows.get(0).keySet()));
        assertEquals("Biệt Đội Sấm Sét", rows.get(0).get("title"));
        assertEquals(3L, ((Number) rows.get(0).get("so_luot_dat")).longValue());
        assertEquals(9L, ((Number) rows.get(0).get("tong_ve")).longValue());
        assertEquals("Hành Tinh Cát Đỏ", rows.get(1).get("title"));
        assertEquals("Nụ Cười Mùa Thu", rows.get(2).get("title"));
    }
}

# Bài làm CinemaBox – Database + Backend

Họ tên:Đỗ Đức Cương
Mã sinh viên:PTIT-HN-044
Lớp:HN-K24_CNTT4

## Pha 1 (không dùng AI)

Tự đánh dấu phần đã xong trước mốc 1 (chỉ để GV tham khảo, không thay cho kết quả chấm):

- [x] I1  - [x] I2  - [x] I3  - [x] Endpoint GET /api/bookings/{id}
- [x] F1  - [x] F2  - [x] F3  - [x] API khách hàng (tạo, xem, danh sách, validate, lỗi)

Ghi chú (nếu có):

## Pha 2 (được dùng AI)

### Cách bạn chống bán vượt số ghế khi nhiều người đặt cùng lúc

Em chọn khóa bi quan ở mức dòng dữ liệu bằng `@Lock(LockModeType.PESSIMISTIC_WRITE)` (`SELECT ... FOR UPDATE`) trên bảng `showtimes` thông qua `ShowtimeRepository.findByIdForUpdate`, kết hợp thêm ràng buộc `CHECK (available_seats >= 0)` ngay trong `schema.sql` làm lớp bảo vệ cuối cùng. Cách này tuần tự hóa các giao dịch đồng thời vào cùng một suất chiếu nên không xảy ra race condition hay từ chối nhầm khi còn ghế, đồng thời vẫn cho phép các suất chiếu khác nhau chạy song song và tận dụng `LOCK_TIMEOUT=10000` đã cấu hình sẵn. Em đã kiểm chứng bằng 3 test đa luồng (`ExecutorService` + `CountDownLatch` + `TestRestTemplate`) trong `BookingFlowTest`: 16 luồng đặt cùng 1 suất 8 ghế, 24 luồng đặt đồng thời 2 suất, và 10 luồng đặt đồng thời lẫn thanh toán lỗi.

### Cách bạn hoàn tác khi thanh toán lỗi

Phương thức `BookingService.create` được bọc trong `@Transactional`. Sau khi kiểm tra đủ ghế và trừ `available_seats` (kèm `saveAndFlush`), hệ thống mới gọi `paymentGateway.charge(customerId, totalAmount)`. Khi cổng thanh toán từ chối và ném `PaymentFailedException` (một `RuntimeException`), Spring tự động rollback toàn bộ transaction đang mở (khôi phục `available_seats` về nguyên trạng và không lưu bản ghi `CONFIRMED` nào), sau đó `GlobalExceptionHandler` bắt `PaymentFailedException` và trả về HTTP `402 PAYMENT_FAILED`.

### Test bạn đã viết (tên lớp, tên test, mỗi test kiểm tra điều gì)

- `SqlVerificationTest`:
  - `i1PhimDai`, `i2SuatTheoGia`, `i3VeDaHuy`, `f2DoanhThuTheoPhong`, `f3PhimBanChay`: chạy trực tiếp các tệp SQL trên H2 `MODE=MySQL`, kiểm tra đúng tập dòng, tên cột và thứ tự sắp xếp.
  - `f1PromotionsConstraints`: kiểm tra tạo bảng `promotions`, giá trị mặc định `created_at`, `movie_id` cho phép `NULL`, và các ràng buộc chặn mã trùng, `movie_id` sai, `discount_percent` ngoài `1..50`, `valid_to < valid_from`, `NULL`/vượt độ dài `code`.
- `Phase1ApiTest`:
  - `getBookingDetail_thanhCongCaVeDaHuy`, `getBookingDetail_khongTonTaiTra404`: kiểm tra `GET /api/bookings/{id}` đủ 7 trường (kể cả vé `CANCELLED`) và lỗi `404 NOT_FOUND`.
  - `createAndGetCustomer_macDinhStandardVaDocLaiDuoc`, `createCustomer_validationFailedVaEmailTrung`, `customerErrors_jsonHongVaIdKhongTonTai`, `listCustomers_phanTrangSapXepVaLoiThamSo`: kiểm tra tạo khách `201`, mặc định `STANDARD`, `400 VALIDATION_FAILED` kèm `details`, trùng email `409 CONFLICT`, JSON hỏng/tham số sai `400 BAD_REQUEST`, phân trang và sắp xếp `createdAt DESC`.
- `BookingFlowTest`:
  - `datVeThanhCong_khachStandardVaGoldGiam15PhanTram`: kiểm tra đặt vé `201`, giảm giá `15%` làm tròn xuống cho khách `GOLD`, trừ ghế và lưu `CONFIRMED` kèm `paymentRef`.
  - `datVeDungBangSoGheVaVuotSoGhe`: kiểm tra đặt hết đúng số ghế còn lại và trả `409 NOT_ENOUGH_SEATS` khi vượt quá (dữ liệu không đổi).
  - `datVeDuLieuSaiVaKhongTonTai`: kiểm tra `quantity` ngoài `1..8` / thiếu trường trả `400 VALIDATION_FAILED`, khách/suất không tồn tại trả `404 NOT_FOUND`.
  - `thanhToanBiTuChoi_tra402VaHoanTacDuLieu`: kiểm tra khi tổng tiền > 1.000.000 trả `402 PAYMENT_FAILED` và `available_seats` được hoàn tác nguyên vẹn.
  - `huyVeConfirmed_traLaiGheVaChanHuyLanHai`: kiểm tra `POST /api/bookings/{id}/cancel` trả `200`, cộng lại ghế, hủy lần hai trả `409 INVALID_STATE`, không tồn tại trả `404`.
  - `rangBuocDb_chanSoGheAm`: kiểm tra câu lệnh SQL cập nhật `available_seats = -1` bị CSDL chặn.
  - `datVeDongThoiMotSuat_banDungSoGheKhongVuotKhongTuChoiNham`, `datVeDongThoiHaiSuat_khongSuatNaoBanVuot`, `datVeDongThoiLanThanhToanLoi_maTraVeVaDuLieuDung`, `kiemTraDeserializeBookingResponse`: kiểm tra đồng thời nhiều luồng trên 1 suất, 2 suất và khi lẫn request thanh toán lỗi.

### Nhật ký dùng AI

| # | Bạn hỏi AI điều gì | AI gợi ý gì | Bạn giữ / sửa / bỏ, vì sao |
|---|---|---|---|
| 1 | Cách chống bán vượt ghế khi nhiều người đặt cùng lúc có gọi cổng thanh toán 80 ms | Gợi ý dùng `@Lock(LockModeType.PESSIMISTIC_WRITE)` trên `showtimes` kết hợp `CHECK (available_seats >= 0)` thay cho optimistic locking (`@Version`) hoặc trừ ghế trước ngoài transaction | **Giữ** khóa bi quan + `CHECK`, **bỏ** phương án trừ ghế trước ngoài transaction vì khi có request thanh toán lỗi đồng thời dễ gây `409 NOT_ENOUGH_SEATS` nhầm cho request hợp lệ. Đã kiểm chứng bằng test `datVeDongThoiLanThanhToanLoi_maTraVeVaDuLieuDung` chạy 10 luồng song song (5 luồng `201`, 5 luồng `402`, ghế khớp tuyệt đối). |
| 2 | Cách hoàn tác số ghế khi `FakePaymentGateway.charge` ném `PaymentFailedException` | Gợi ý bọc `BookingService.create` trong `@Transactional`, thực hiện `saveAndFlush` số ghế mới trước khi gọi `charge()` để Spring tự rollback khi có `RuntimeException` | **Giữ** thiết kế rollback qua `@Transactional` và **bổ sung** `BigDecimal` với `RoundingMode.FLOOR` cho phép tính giảm giá 15% hạng `GOLD` để tránh sai số số thực dấu phẩy động. Đã kiểm chứng qua `thanhToanBiTuChoi_tra402VaHoanTacDuLieu`. |
| 3 | Cách viết test đồng thời và test hủy vé ở phần nâng cao | Gợi ý dùng `ExecutorService`, `CountDownLatch` và `TestRestTemplate` trên `RANDOM_PORT` cùng `findByIdForUpdate` trên `Booking` trước khi khóa `Showtime` khi hủy vé | **Giữ** thứ tự khóa `Booking -> Showtime` trong `cancel` (vì `create` không khóa `Booking` nên không gây deadlock) và **sửa** `List.nCopies` thành `Collections.nCopies` khi biên dịch test. Đã chạy `./gradlew.bat test` đạt 24/24 test xanh. |

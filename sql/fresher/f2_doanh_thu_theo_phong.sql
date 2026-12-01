-- F2. Doanh thu theo phòng chiếu (xem đề). Viết MỘT câu SELECT bên dưới, kết thúc bằng dấu ;
SELECT
    room.id,room.name,
    COUNT(booking.id) AS so_xuat,
    SUM(booking.total_amount) AS total_amount
FROM room
LEFT JOIN bookings ON room.id = bookings.room_id
WHERE booking.stattus = 'CONFIRMED'
GROUP BY room.id,room.name;

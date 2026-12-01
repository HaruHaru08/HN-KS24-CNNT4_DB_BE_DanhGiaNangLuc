-- I3. Danh sách vé đã huỷ (xem đề). Viết MỘT câu SELECT bên dưới, kết thúc bằng dấu ;
SELECT b.booking_id,c.full_name,c.email,m.title,c.created_at
FROM bookings AS b
JOIN customers AS c ON b.customer_id = c.id
JOIN movies AS m ON b.movie_id = m.id
WHERE b.status = 'CANCELLED'
ORDER BY c.created_at DESC;
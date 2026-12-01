-- I2. Suất chiếu giá từ 90.000 đến 110.000 còn ghế (xem đề). Viết MỘT câu SELECT bên dưới, kết thúc bằng dấu ;
SELECT m.title,r.room_name,s.start_time,s.price
FROM showtimes AS s
JOIN movies AS m ON s.movie_id = m.id
JOIN rooms AS r ON s.room_id = r.id
WHERE s.price BETWEEN 90000 AND 110000
AND s.available_seats > 0
ORDER BY s.price DESC,s.start_time ASC;
-- F3. Phim bán chạy (xem đề). Viết MỘT câu SELECT bên dưới, kết thúc bằng dấu ;
SELECT b.title,COUNT(b.status) AS so_luot_dat,SUM(b.quantity) AS tong_ve
FROM bookings AS b
GROUP BY b.title
ORDER BY tong_ve DESC, b.title ASC;
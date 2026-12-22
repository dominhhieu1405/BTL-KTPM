# Báo cáo Pha 2

Ngày đo: 22/12/2026, trên Kaggle CPU.

Pha 2 giữ nguyên kiến trúc modular monolith và công nghệ của Pha 1, chỉ sửa những chỗ chậm hoặc chưa đúng. So với Pha 1, ở mức 400 người dùng ảo (VU):

- Xem phim nhanh gấp 2,1 lần (1.242 → 2.648 request/giây).
- Xem danh sách vé nhanh gấp 5,7 lần (334 → 1.911 request/giây).
- Đặt vé nhanh gấp 1,9 lần (154 → 287 request/giây), nhưng p95 vẫn là 1,33 giây, chưa đạt mục tiêu dưới 1 giây.

## 1. Vấn đề của Pha 1 và cách sửa

| Vấn đề ở Pha 1 | Cách sửa ở Pha 2 |
|---|---|
| Xem danh sách vé bị N+1: 20 vé thì chạy 21 câu truy vấn | Lấy đúng các cột cần hiển thị bằng một câu truy vấn |
| Mỗi lần đặt vé đọc toàn bộ ghế của phòng, rồi kiểm tra và ghi từng ghế một | Chỉ đọc các ghế khách chọn, kiểm tra và ghi theo lô |
| Lần xem phim nào cũng vào database | Cache trong bộ nhớ ([ADR-003](adr/003-cache-phim.md)), thêm index cho danh sách phim |
| Hủy vé là xóa hẳn dữ liệu, không còn lịch sử | Chuyển vé sang trạng thái `CANCELLED` và trả lại ghế |
| Đặt trúng ghế đã có người trả về lỗi 400 chung chung | Trả `409 SEAT_ALREADY_BOOKED` |
| Hai người đặt hai ghế khác nhau trong cùng suất vẫn phải chờ nhau | Dùng khóa chia sẻ, chống trùng ghế bằng unique index ([ADR-002](adr/002-khoa-chia-se-khi-dat-ve.md)) |

## 2. Cách đo

Bốn phiên bản được đo trong cùng một phiên Kaggle, cùng bộ k6 và cùng cách tạo dữ liệu:

| Tên trong bảng | Tên trong file CSV | Commit | Nội dung |
|---|---|---|---|
| Pha 1 | `phase-1` | tag `phase-1-baseline` | Bản gốc |
| Tối ưu truy vấn + cache | `cache` | `5ac06e8` | Sửa N+1, ghi theo lô, index, cache phim |
| Hủy mềm | `lock-before` | tag `lock-before` | Thêm hủy mềm và mã lỗi mới |
| Khóa chia sẻ | `lock-after` | tag `lock-after` | Bản cuối của Pha 2 |

Ba kịch bản:

- **Xem phim:** nửa số request là danh sách, nửa còn lại là chi tiết phim. Nghỉ 100 ms giữa hai lần gọi.
- **Danh sách vé:** mỗi người dùng có 20 vé. Nghỉ 100 ms giữa hai lần gọi.
- **Đặt vé:** đặt 8 ghế rồi hủy ngay, làm liên tục không nghỉ. Mỗi người có ghế riêng nên không ai tranh ghế của ai. Số request/giây tính cả đặt và hủy, còn p95 chỉ tính lúc đặt.

Mỗi kịch bản chạy ở 50, 100, 200 và 400 VU, mỗi mức 3 lượt. Mỗi lượt chạy nóng 30 giây rồi đo 120 giây. Mỗi vòng đo tạo lại database từ đầu, và vòng 2 đảo thứ tự các phiên bản để giảm ảnh hưởng khi máy nhanh hoặc chậm dần. Các bảng bên dưới ghi trung vị của 3 lượt.

Máy đo: Intel Xeon 2.20 GHz, 4 vCPU, 30 GiB RAM, Java 21, PostgreSQL 16, k6 2.4. API chạy với `-Xms256m -Xmx768m`. API, database và k6 dùng chung 4 vCPU này.

Mục tiêu: p95 đọc dưới 500 ms, p95 đặt vé dưới 1.000 ms, lỗi dưới 1%.

## 3. Kết quả

Tổng cộng 144 lượt đo tải, không lượt nào có request lỗi.

![Request/giây trước và sau Pha 2](performance/pha-2-request-giay.svg)

### Xem phim

| VU | Pha 1 (req/s) | Pha 2 (req/s) | Pha 1 p95 (ms) | Pha 2 p95 (ms) |
|---:|---:|---:|---:|---:|
| 50 | 477 | 485 | 7 | 4 |
| 100 | 932 | 968 | 14 | 5 |
| 200 | 1.247 | 1.881 | 111 | 15 |
| 400 | 1.242 | 2.648 | 417 | 103 |

Ở 50 và 100 VU hai bản gần bằng nhau, vì người dùng ảo nghỉ 100 ms giữa hai lần gọi nên server chưa phải làm hết sức. Từ 200 VU thì Pha 1 không tăng được nữa.

Sau khi có cache, CPU của database gần như bằng 0 (Pha 1 dùng khoảng 31% ở 400 VU). Lúc này riêng k6 đã dùng khoảng 57% CPU của máy, nên con số 2.648 còn bị giới hạn bởi chính công cụ đo.

### Danh sách vé

| VU | Pha 1 (req/s) | Pha 2 (req/s) | Pha 1 p95 (ms) | Pha 2 p95 (ms) |
|---:|---:|---:|---:|---:|
| 50 | 338 | 481 | 86 | 5 |
| 100 | 333 | 960 | 303 | 6 |
| 200 | 337 | 1.756 | 779 | 33 |
| 400 | 334 | 1.911 | 1.453 | 166 |

Đây là chỗ cải thiện nhiều nhất, nhờ bỏ N+1. Pha 1 đứng ở khoảng 335 request/giây ngay từ 50 VU, thêm người chỉ làm tăng thời gian chờ.

### Đặt vé

Request/giây qua từng bước:

| VU | Pha 1 | Tối ưu truy vấn + cache | Hủy mềm | Khóa chia sẻ |
|---:|---:|---:|---:|---:|
| 50 | 80 | 176 | 167 | 261 |
| 100 | 115 | 242 | 229 | 263 |
| 200 | 146 | 269 | 256 | 273 |
| 400 | 154 | 274 | 278 | 287 |

p95 lúc đặt vé (ms):

| VU | Pha 1 | Tối ưu truy vấn + cache | Hủy mềm | Khóa chia sẻ |
|---:|---:|---:|---:|---:|
| 50 | 487 | 226 | 329 | 210 |
| 100 | 743 | 399 | 424 | 387 |
| 200 | 1.369 | 765 | 806 | 786 |
| 400 | 2.248 | 1.385 | 1.365 | 1.333 |

- Phần lớn cải thiện đến từ việc giảm số câu truy vấn.
- Hủy mềm làm p95 tăng ở 50 và 100 VU. Có thể do vé đã hủy vẫn nằm trong bảng, mà lượt đo nào cũng đặt rồi hủy rất nhiều vé.
- Ở 400 VU không phiên bản nào đạt mục tiêu 1.000 ms.

### Riêng phần đổi khóa

![Đặt vé trước và sau khi đổi khóa](performance/pha-2-doi-khoa.svg)

Khóa chia sẻ giúp tăng 57% ở 50 VU và 15% ở 100 VU. Ở hai mức này cả 3 lượt của bản mới đều cao hơn mọi lượt của bản cũ. Ở 200 và 400 VU chỉ hơn 7% và 3%, các lượt đo nằm chồng lên nhau, nên chưa đủ để nói là nhanh hơn.

Lý do có thể là cách chia suất chiếu trong bài đo: 50 VU dồn vào 2 suất nên hay phải chờ khóa, còn 400 VU chia ra 11 suất. Trong khi đó API chỉ có 10 kết nối database (mặc định của HikariCP), nên cùng lúc có tối đa 10 lượt đặt được xử lý và ít khi trùng suất. Nhóm chưa đo riêng để kiểm chứng điều này.

### Tranh cùng một ghế

Cho 10, 25 và 50 người cùng đặt một ghế, mỗi mức 3 lượt, trên cả bản khóa cũ và khóa mới. Cả 18 lượt đều chỉ có một người đặt được, những người còn lại nhận `409 SEAT_ALREADY_BOOKED`. Kiểm tra lại trong database không có ghế nào bị đặt trùng.

Pha 1 không chạy bài này vì khi đó API chưa trả mã 409.

## 4. Hạn chế

- API, database và k6 chạy chung một máy nên tranh CPU của nhau. Số liệu dùng để so sánh các phiên bản, không phải công suất khi chạy thật.
- Mỗi mức chỉ đo 3 lượt, nên chênh lệch vài phần trăm không có nhiều ý nghĩa.
- Bước "tối ưu truy vấn + cache" gộp nhiều thay đổi, không tách được từng thay đổi đóng góp bao nhiêu.
- Bài đo đặt vé nặng hơn thực tế: ai cũng đặt 8 ghế rồi hủy ngay, không nghỉ.
- Đặt vé ở 400 VU vẫn chậm hơn mục tiêu. Nếu làm tiếp, nên thử thay đổi số kết nối database trước.

## 5. Dữ liệu

- [Kết quả từng lượt (CSV)](performance/kaggle-cpu-2026-12-22-summary.csv)
- [Môi trường, commit và kết quả kiểm tra trùng ghế](performance/kaggle-cpu-2026-12-22-evidence.json)
- [Notebook](../load-test/cinema-kaggle-phase2.ipynb)

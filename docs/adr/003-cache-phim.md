# ADR-003: Cache phim trong bộ nhớ

- Trạng thái: Accepted
- Ngày: 2026-12-22

## Bối cảnh

Danh sách và chi tiết phim được đọc nhiều nhưng ít khi thay đổi. Ở Pha 1, lần xem nào cũng truy vấn database.

## Quyết định

`MovieService` dùng Caffeine, cache ngay trong tiến trình API:

| Dữ liệu | Số lượng tối đa | Thời gian giữ |
|---|---:|---:|
| Chi tiết phim | 1.000 phim | 60 giây |
| Trang danh sách | 100 trang | 30 giây |

Khi thêm, sửa hoặc xóa phim, toàn bộ cache bị xóa sau khi transaction commit.

Không dùng Redis vì hệ thống chỉ chạy một tiến trình API, thêm một dịch vụ nữa chưa cần thiết.

Trạng thái ghế không được cache, vì khách cần thấy ghế còn trống tại thời điểm xem.

## Hệ quả

- Đọc phim lặp lại không cần vào database.
- Nếu sau này chạy nhiều API, sửa phim ở máy này thì máy khác có thể còn dữ liệu cũ tối đa 60 giây.
- Sửa một phim cũng xóa cache của mọi phim. Chấp nhận được vì Admin ít sửa.

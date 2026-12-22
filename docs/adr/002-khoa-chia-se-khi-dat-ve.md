# ADR-002: Khóa chia sẻ khi đặt vé

- Trạng thái: Accepted
- Ngày: 2026-12-22

## Bối cảnh

Ở Pha 1, mỗi lần đặt vé khóa độc quyền hàng suất chiếu. Hai người đặt hai ghế khác nhau của cùng một suất vẫn phải chờ nhau, dù không tranh ghế.

Khóa này đang làm hai việc: không cho đặt trùng ghế, và không cho đặt vé vào suất đang bị hủy.

## Quyết định

Tách hai việc đó ra:

- Đặt vé dùng khóa chia sẻ (`PESSIMISTIC_READ`). Hủy suất vẫn dùng khóa độc quyền (`PESSIMISTIC_WRITE`), nên hai thao tác này vẫn phải chờ nhau.
- Trùng ghế do unique index `uq_active_showtime_seat` chặn. Người đến sau nhận `409 SEAT_ALREADY_BOOKED`.
- Ghế được lưu theo thứ tự ID để hai người chọn [A, B] và [B, A] không bị deadlock.

Không bỏ hẳn khóa, vì khi đó có thể đặt được vé vào suất vừa bị hủy.

## Hệ quả

- Người đặt ghế khác nhau không còn chờ nhau.
- Tính đúng đắn phụ thuộc vào unique index, không được xóa index này.
- Hủy suất phải chờ các booking đang ghi dở của suất đó xong.

Các tình huống đặt vé cùng lúc có test trong `BookingConcurrencyIntegrationTest`. Hai bản để so sánh hiệu năng là tag `lock-before` và `lock-after`, kết quả đo nằm trong [báo cáo Pha 2](../bao-cao-pha-2.md).

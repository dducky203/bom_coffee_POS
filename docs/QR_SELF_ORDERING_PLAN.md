# Kế hoạch triển khai QR Self-Ordering

## Phân tích hiện trạng

- Frontend: React 18, Vite, React Router, TanStack Query và Tailwind CSS.
- Backend: Spring Boot, Spring Security stateless với JWT, Spring Data JPA.
- Database: Flyway migrations trong `backend/src/main/resources/db/migration`.
- Realtime: STOMP/WebSocket đã dùng cho cập nhật order và KDS.
- Bàn: `restaurant_tables` chỉ lưu thông tin bàn và trạng thái. Chưa có QR token hoặc bật/tắt QR.
- Order: nhân viên tạo order, thêm món và checkout trực tiếp. Chưa có phiên phục vụ hoặc yêu cầu khách gửi để duyệt.
- Security: hiện gần như mọi API ngoài auth/health đều yêu cầu JWT; chưa có phạm vi xác thực riêng cho khách QR.
- Frontend: `/dashboard/...` là vùng POS nội bộ có bảo vệ đăng nhập; customer QR chạy riêng tại `/table-:tableId` và không dùng POS layout.

Không nên dùng trạng thái bàn hiện tại làm session khách: nó không phân biệt được hai lượt khách tại cùng bàn và không thể thu hồi quyền của QR session cũ sau thanh toán.

## Đề xuất kiến trúc

1. Bổ sung `qr_token` duy nhất và `qr_enabled` vào `restaurant_tables`; tạo token ngẫu nhiên phía backend. Route in QR lấy public base URL từ cấu hình môi trường.
2. Tạo `table_sessions` cho từng lượt phục vụ. Mỗi bàn chỉ có một session ACTIVE/PAYMENT_REQUESTED. Khách đổi QR token lấy session credential có quyền giới hạn; mọi thao tác public xác thực session tại backend.
3. Tạo `order_requests` và `order_request_items`. Khách gửi yêu cầu với idempotency key; backend tự lấy giá và kiểm tra product/options. Request PENDING chưa làm thay đổi order hoặc hóa đơn.
4. Nhân viên duyệt toàn bộ yêu cầu trong POS. Trong transaction, backend xác nhận một lần, thêm món được chấp nhận vào order đang mở của bàn (hoặc tạo order khi phù hợp), rồi phát WebSocket event. Mặc định duyệt thủ công.
5. Customer UI dùng layout public riêng tại `/table-:tableId`; giỏ hàng theo session trên thiết bị, theo dõi món lấy từ dữ liệu backend và polling fallback khi WebSocket không khả dụng.
6. Yêu cầu gọi nhân viên/thanh toán dùng service request riêng có trạng thái, chống spam; checkout vẫn gọi nghiệp vụ hiện tại và chỉ đóng session sau khi thanh toán thành công.

## Các giai đoạn

### Giai đoạn 1 — Nền tảng bàn và QR

- Migration QR token/enabled, sinh token cho bàn cũ khi cần.
- API quản trị tạo, bật/tắt, tạo lại QR; endpoint public chỉ xác minh QR và trả dữ liệu bàn tối thiểu.
- Quản lý bàn hiển thị QR, sao chép link, tải/in QR từng bàn và hàng loạt.
- Route public báo QR không hợp lệ hoặc QR bị tắt.

### Giai đoạn 2 — Phiên phục vụ và yêu cầu gọi món

- Migration và entity/repository/service cho session và order request/items.
- Public session join/refresh/read APIs với session credential giới hạn.
- Submit idempotent request; kiểm tra session đang mở, menu/giá/options và giới hạn input ở backend.
- Internal APIs liệt kê, xác nhận/từ chối; xác nhận dùng transaction/locking và tái sử dụng order hiện tại.
- WebSocket events sau commit; frontend POS có danh sách và chi tiết request chờ.

### Giai đoạn 3 — Customer ordering

- Customer layout mobile-first, menu/danh mục/tìm kiếm, chi tiết tùy chọn, giỏ hàng theo session.
- Gửi request và màn theo dõi trạng thái món/request, đọc từ dữ liệu backend.
- Realtime và fallback; xử lý reload, timeout, offline và session hết hạn.

### Giai đoạn 4 — Hỗ trợ, checkout và vận hành

- Gọi nhân viên/yêu cầu thanh toán có rate limit và trạng thái xử lý.
- Chặn gọi món khi đang chờ thanh toán; hỗ trợ nhân viên mở lại khi phù hợp.
- Đóng session sau checkout thành công; session cũ bị thu hồi.
- Rà soát bảo mật, responsive, tài liệu triển khai domain/HTTPS và báo cáo nếu dữ liệu nguồn hiện tại hỗ trợ.

## Hợp đồng dữ liệu/API dự kiến

- Public: `POST /api/v1/public/qr/{token}/join`, `GET /api/v1/public/qr/session`, `GET /api/v1/public/qr/menu`, `POST /api/v1/public/qr/order-requests`, `POST /api/v1/public/qr/help`.
- Internal: `GET /api/v1/qr/requests`, `POST /api/v1/qr/requests/{id}/confirm`, `POST /api/v1/qr/requests/{id}/reject`, `GET/PUT /api/v1/qr/settings`; API quản lý mã QR đặt dưới `/api/v1/tables/{id}/qr`.
- WebSocket nội bộ thông báo request mới/cập nhật; customer event phải giới hạn theo session credential, không phát dữ liệu session lên topic công khai.
- DTO public không trả thông tin quản trị, tồn kho nội bộ, giá vốn hoặc dữ liệu khách ở bàn khác.

## Rủi ro cần kiểm soát

- QR cố định có thể bị chụp và dùng từ xa; session token không chứng minh khách có mặt. Giai đoạn đầu nên cho phép join session chỉ khi bàn đang phục vụ, kèm khả năng cấu hình PIN phiên/xác nhận nhân viên về sau.
- Nhiều điện thoại cùng bàn cần cùng session và cùng order, nhưng giỏ trước khi gửi phải riêng theo thiết bị.
- Race giữa checkout và request mới phải khóa/kiểm tra session trong transaction; request tới sau khi session đóng bị từ chối.
- Giá/topping/options phải tính lại tại backend; không nhận tổng tiền từ client.
- Chưa rõ hỗ trợ nhiều chi nhánh hay xác nhận tự động; phạm vi hiện tại có vẻ là một chi nhánh và mặc định duyệt thủ công theo yêu cầu.

## Phạm vi đề xuất cho lần triển khai

Triển khai tuần tự cả bốn giai đoạn trong cùng hệ thống, không thay công nghệ hiện có. Bắt đầu giai đoạn 1, sau đó chỉ tiếp tục giai đoạn phụ thuộc khi API và nghiệp vụ trước đã hoàn tất. Tính năng thanh toán online không nằm trong phạm vi; khách chỉ gửi yêu cầu nhân viên thanh toán bằng checkout POS hiện tại.

## Triển khai hiện tại

- Migration V6–V15 tạo QR token, phiên bàn, yêu cầu gọi món/hỗ trợ, PIN phiên, duyệt một phần, cấu hình, giá chụp theo dòng món, trạng thái hết món, audit phiên và bảng nhật ký trạng thái cho báo cáo. Flyway được bật với baseline 5 cho database đã có schema cũ.
- Admin quản lý QR từng bàn, in/tải PNG hoặc SVG và in hàng loạt. QR dùng `/table-{tableId}`; đường dẫn POS cũ được chuyển vào `/dashboard/...`.
- Nhân viên mở phiên, xác nhận hoặc từ chối yêu cầu trong **Đơn khách tự gọi**. Khách dùng menu riêng, giỏ theo session, gửi yêu cầu, theo dõi món và yêu cầu hỗ trợ/thanh toán.
- Đơn đã xác nhận dùng `OrderService` hiện có và KDS hiện có. Checkout hoặc hủy đơn đóng phiên. Yêu cầu chờ phải xử lý trước checkout.
- Giao diện khách nhận tín hiệu cập nhật qua SSE có xác thực bằng session credential trong header; sau sự kiện, điện thoại tải lại snapshot của đúng bàn. Polling 10 giây làm dự phòng khi SSE mất kết nối. Kênh STOMP thông báo tức thì cho POS/KDS. SSE chỉ gửi tín hiệu làm mới, không gửi dữ liệu bàn qua topic công khai.
- PIN theo phiên có giới hạn số lần thử, thời hạn token và khả năng tạo lại. Quản trị có thể cấu hình duyệt thủ công/tự động, giới hạn yêu cầu và quyền thao tác khách. Nhân viên duyệt một phần kèm lý do. POS có lịch sử yêu cầu theo bộ lọc; dashboard hiển thị tỷ lệ QR, thời gian duyệt/pha chế và doanh thu theo kỳ. Kiểm thử tích hợp bảo đảm yêu cầu chưa duyệt không tính tiền, gửi lại không tạo trùng, duyệt không tạo trùng món và giá snapshot đúng khi duyệt một phần.
- Trước production cần chạy migration trên MySQL/TiDB staging và kiểm thử bằng điện thoại iOS/Android thật. Mô hình hiện tại không có chi nhánh hoặc chức năng chuyển/gộp/tách bàn; xem [runbook](QR_SELF_ORDERING_RUNBOOK.md).

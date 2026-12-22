# Vận hành QR Self-Ordering

## Chuẩn bị môi trường

1. Cấp domain HTTPS cho frontend và backend. Đặt `VITE_PUBLIC_ORDER_URL`, `VITE_API_URL`, `VITE_WS_URL` khi build frontend; đặt các biến backend trong [`.env.example`](../.env.example) ở môi trường chạy. Không đưa file chứa giá trị thật vào Git.
2. Cấu hình `CORS_ALLOWED_ORIGIN_PATTERNS` chỉ gồm domain frontend được phép. STOMP nội bộ yêu cầu JWT; khách dùng SSE với `X-QR-Session`, không dùng topic WebSocket nội bộ.
3. Áp dụng Flyway V6–V15 trên bản sao lưu database trước khi bật ở cửa hàng. V6 sinh token cho bàn cũ; V7 tạo phiên/yêu cầu; V8–V14 bổ sung PIN, duyệt một phần, cấu hình, giá chụp theo dòng, hết món và audit phiên; V15 bảo đảm bảng nhật ký trạng thái món cho báo cáo thời gian pha chế.
4. Đổi các mật khẩu và khóa đã từng được đặt mặc định trong cấu hình cũ. Cấu hình hiện tại yêu cầu giá trị từ môi trường.
5. Kiểm tra điện thoại thực trên Wi-Fi cửa hàng và mạng di động: mở QR, tải menu/ảnh, gửi yêu cầu, nhận SSE, yêu cầu thanh toán. Kiểm tra log proxy không ghi `X-QR-Session`.

## Luồng phục vụ

1. Quản trị vào **Quản lý bàn** để xem/in QR sau khi đã cấu hình public URL. Mỗi bàn dùng link cố định `/table-<id>`. Khách quét để vào menu và backend tự mở phiên nếu cần.
2. Mỗi bàn có tối đa một phiên QR mở. Nhiều điện thoại tại bàn dùng chung phiên, mỗi tab giữ giỏ riêng. Từ **Đơn khách tự gọi → Phiên QR đang mở**, bấm **Mở đơn / trả bàn** để xử lý lượt khách đang phục vụ.
3. Khách chọn món, size mặc định L, tùy chọn đồ uống và topping; menu đánh dấu **Hết món**. Giỏ được lưu theo session. Gửi lại cùng nội dung dùng idempotency key cũ.
4. Chế độ thủ công: yêu cầu nằm ở **Chờ duyệt**, chưa tính tiền và chưa vào KDS. Nhân viên xác nhận toàn bộ, chọn một phần kèm lý do hoặc từ chối. Chế độ tự động dùng cùng kiểm tra backend và thêm thẳng vào đơn/KDS.
5. Yêu cầu hỗ trợ có bước **Tiếp nhận** và **Đã xử lý**. Yêu cầu thanh toán khóa gửi món mới; nhân viên có thể mở lại khi chưa thanh toán.
6. Khi khách dùng xong, bấm **Thanh toán & trả bàn**. Hóa đơn tính các món đã giao, yêu cầu QR chưa duyệt được hủy và bàn chuyển về Trống. Khi khách rời đi trước khi dùng món, bấm **Hủy đơn & trả bàn** trong tùy chọn giỏ của màn Order. Thao tác này hủy đơn và các yêu cầu QR đang chờ, đồng thời trả bàn.
7. Cả hai thao tác đều đóng phiên QR. Đơn và yêu cầu của lượt cũ lưu trong lịch sử. Khách sau quét cùng mã QR để bắt đầu phiên mới. Thao tác **Đóng phiên QR** riêng chỉ kết thúc phiên QR hiện tại của đơn.

## Cấu hình và báo cáo

- Quản trị sửa cấu hình tại **Đơn khách tự gọi**: bật/tắt QR, duyệt tự động, âm báo, gọi thêm, xem tổng tiền, gọi nhân viên, yêu cầu thanh toán, giới hạn dòng/số lượng/giá trị, giãn cách gửi và thời hạn token.
- **Lịch sử yêu cầu QR** lọc theo trạng thái, bàn và ngày, phân trang 10 dòng. **Báo cáo doanh thu** hiển thị tỷ lệ hóa đơn có món QR, doanh thu nguồn QR/nhân viên từ hóa đơn đã thanh toán, thời gian duyệt/pha chế và món QR bán nhiều.
- Ứng dụng hiện không có mô hình chi nhánh hoặc thao tác chuyển/gộp/tách bàn. Các tùy chọn theo chi nhánh và đồng bộ những thao tác đó chỉ áp dụng khi hệ thống bổ sung nghiệp vụ tương ứng.

## Kiểm thử trước khi triển khai

- `npm test` và `npm run build` cho frontend.
- Chạy `mvn test` trong `backend` với JDK 21. Kiểm thử QR dùng H2 và bao gồm giá chụp theo dòng, duyệt một phần, chống trùng và token hết hạn.
- Chạy `npx playwright test tests/ui/qr-ordering.spec.js` cho 390px và 820px; chạy ca responsive POS trong `tests/ui/order-options.spec.js`.
- Chạy migration trên MySQL/TiDB staging từ bản sao dữ liệu thật, sau đó kiểm tra mở phiên, thanh toán, khởi động lại backend và khóa phiên cũ. Môi trường lập trình hiện không có Docker hoặc database staging để tự thực hiện bước này.

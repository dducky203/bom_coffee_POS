# KDS tự nhận món

Màn hình `/kds` phục vụ việc xem và làm món, không yêu cầu pha chế bấm nhận hoặc hoàn thành. Nhân viên gửi order thì món thuộc pha chế được tự nhận tại backend. Chỉ thao tác trên KDS khi cần **Hủy món**.

## Luồng sử dụng

1. Gửi order: món mới được tạo ở trạng thái `IN_PROGRESS`, `startedQuantity = quantity`, completed/served = 0. Không cần mở KDS để tự nhận; không có request START tự chạy từ trình duyệt.
2. KDS gom theo ID sản phẩm, cộng tổng số lượng còn làm giữa các bàn kể cả khác topping. Mỗi dòng giữ công thức, ghi chú, bàn, mã đơn và thời gian riêng. Sản phẩm khác ID không gộp dù trùng tên.
   Khi gọi đồ uống, Size và Nóng/Lạnh dùng dropdown custom chung của hệ thống. Size mặc định L (S/M/L hoặc Không chọn); Nóng/Lạnh mặc định Không chọn. Hai mục không bắt buộc và không tự cộng tiền; bỏ chọn thì không gửi thuộc tính tương ứng. Món không có tùy chọn đồ uống hoặc thuộc danh mục Khác không bị gán size mặc định.
3. Nhân viên pha chế xem tổng và từng dòng, làm món, giao cho phục vụ. Không có Nhận/Xong/Xong một phần hoặc tab chuyển trạng thái trên KDS.
4. Nhân viên phục vụ xác nhận **Đã giao N** ở đúng dòng trên màn Order khi đã giao đủ số món của dòng, hoặc **Đã giao tất cả** nếu đã giao hết các dòng hiển thị. Xác nhận này đồng thời ghi nhận hoàn thành và phục vụ; KDS tự cập nhật, bỏ dòng đã giao. Không tự đánh dấu hoàn thành theo thời gian.
5. Nếu không làm được, bấm **Hủy món** ở dòng bàn tương ứng và xác nhận. Chỉ hủy cả dòng trên hóa đơn mở, tính lại tiền; không ảnh hưởng bàn khác. Sau khi gửi, muốn sửa số lượng/công thức thì trao đổi với pha chế và hủy/gọi lại. Sửa số lượng trực tiếp chỉ còn cho dữ liệu cũ chưa nhận.
6. Lịch sử mở riêng ở `/kds/history`, lọc ngày, trạng thái, món/bàn/mã đơn và phân trang. Dữ liệu cũ DONE vẫn tra được; luồng mới thường chuyển trực tiếp từ đã nhận sang đã phục vụ hoặc đã hủy.

Món gọi thêm tạo dòng riêng và tự cộng vào tổng. Xác nhận giao/hủy dùng ID, số lượng và version tại thời điểm bấm, không lấy thêm các món mới phát sinh vào yêu cầu đang gửi. Công việc chưa giao được giữ khi tải lại, kết nối lại hoặc qua ngày cho tới khi xác nhận giao hoặc trả bàn; không xóa theo thời điểm mở trình duyệt. Danh mục **Khác** tiếp tục không đưa vào KDS.

## Thanh toán trả bàn

- `POST /orders/{id}/checkout` tự hủy phần chưa giao trước khi tính hóa đơn. Cả món chờ, đang pha hoặc đã xong nhưng chưa giao đều được xử lý; món đã giao và món đã hủy trước đó giữ nguyên.
- Ví dụ dòng 5 ly đã giao 3: giữ nguyên ID và số lượng gốc 5, lưu `cancelledQuantity = 2`, `servedQuantity = 3`, trạng thái CANCELLED, chỉ tính tiền 3 ly. Lịch sử hiện cả Đã phục vụ 3 và Đã hủy 2. Hóa đơn và báo cáo dùng `billableQuantity = quantity - cancelledQuantity`.
- Nếu chưa giao món nào và không có tiền giờ, có thể chốt hóa đơn 0 đồng và trả bàn. Giảm giá được áp dụng sau khi trừ món hủy, không được làm số tiền phải thu âm. Thanh toán nhiều phương thức phải có tổng đúng số tiền sau trừ.
- KDS nhận thông báo sau khi giao dịch commit và bỏ món đã hủy. Audit log ghi `CHECKOUT_CANCEL`, số lượng hủy và số đã giao. Nếu thanh toán lỗi, cả hủy món, tiền, log và trạng thái bàn đều rollback. Version của dòng món ngăn thanh toán ghi đè lượt giao món đồng thời.
- Màn Order hiển thị trước số món sẽ hủy, tiền được trừ và số cần thanh toán khi trả bàn. Cần xác nhận Đã giao cho các món thực sự đã ra bàn trước khi bấm trả bàn.
- **Gửi & thanh toán** (`submit` với `payNow=true`) đi qua phương thức nội bộ `prepay`, giữ nguyên món để pha và tính đủ tiền như luồng trả trước hiện có. Không gọi quy tắc tự hủy của checkout trả bàn.

## Giao diện mobile và tablet

- Nền hàng đợi riêng, thẻ trắng/nền tối với viền 2px, bóng và khoảng cách 20px trên điện thoại, 24px từ 640px. Tổng cần làm hiển thị lớn trong vùng riêng.
- Mỗi dòng bàn là một khung có viền/nền riêng, cách nhau 16px; yêu cầu pha chế luôn hiển thị. Chi tiết mở sẵn, chỉ cần thu gọn khi muốn.
- Mỗi dòng chỉ có một nút Hủy món cao tối thiểu 44px. Không lặp nút thao tác ở đầu nhóm. Món chờ lâu có màu và nhãn cảnh báo.
- Lưới tự chia cột với chiều rộng tối thiểu 280px khi đủ chỗ; điện thoại hẹp dùng một cột. Tên/ghi chú dài xuống dòng, ô tìm kiếm riêng hàng trên mobile.
- Màn hình cao không quá 600px cuộn cả vùng KDS. Xác nhận hủy dùng bảng trượt dưới trên điện thoại, footer giữ nút xác nhận; hỗ trợ safe area và dvh.
- UI test dùng Chrome và viewport/cảm ứng giả lập 320×568, 390×844, 844×390, 768×1024, 820×1180, 1024×768, 1180×820; không phải kiểm thử trên thiết bị vật lý.

## API và đồng bộ

`GET /api/v1/kds/queue` chỉ lấy PENDING/IN_PROGRESS còn số lượng chưa xong, loại đơn hủy và danh mục Khác. Không có chế độ all/history. PENDING cũ vẫn hiện, không cần nút nhận và có thể xác nhận giao từ Order. DONE/SERVED/CANCELLED không trộn vào hàng đợi. Đơn trả trước vẫn được làm và xác nhận giao.

`PATCH /api/v1/kds/preparation` ví dụ từ màn Order:

```json
{
  "action": "SERVE",
  "items": [{ "itemId": 123, "quantity": 2, "expectedVersion": 4 }]
}
```

SERVE nhận tối đa `quantity - servedQuantity`; tự nâng started/completed ít nhất bằng served sau cập nhật, không giảm tiến độ đã có. Toàn bộ phân bổ được kiểm tra trước khi ghi trong một transaction, có audit log và optimistic version. Gửi lại snapshot cũ trả 409. Backend vẫn hỗ trợ giao một phần theo số lượng; giao diện Order hiện xác nhận toàn bộ phần còn lại của từng dòng hoặc các dòng hiển thị. START/COMPLETE được giữ để tương thích client cũ, nhưng KDS mới không gọi hai action này.

`GET /api/v1/kds/history?from=2026-12-21&to=2026-12-21&status=SERVED&keyword=%23123&page=0&size=20`: lọc thời điểm cập nhật theo ngày Việt Nam, trạng thái DONE/SERVED/CANCELLED, keyword theo món/bàn/mã đơn. Size 1–100, mặc định hôm nay. Đây là trạng thái hiện tại của từng dòng, không phải nhật ký mọi lần chuyển trạng thái.

STOMP dùng `/ws/websocket`, nghe `/topic/kds` và `/topic/tables`; backend thông báo sau commit. Khi có món mới, thông báo và đọc số lượng nếu bật âm thanh. Tải snapshot khi kết nối lại; polling KDS 5 giây khi chưa nối socket, 20 giây khi đã nối; Order 10 giây. Không tạo hoặc thay đổi đơn chỉ vì mở KDS.

## Cập nhật và kiểm thử

- Cập nhật cả backend và frontend cùng phiên bản. Thay đổi tự hủy khi trả bàn thêm cột nullable `order_items.cancelled_quantity`; cấu hình Hibernate `ddl-auto=update` hiện tại tự thêm cột khi khởi động backend. V5 chỉ dành cho hệ thống đã quản lý schema bằng Flyway; không chạy lại sau khi Hibernate đã thêm cột.
- Các cột tiến độ/công thức/version từ nâng cấp trước vẫn dùng. Cấu hình hiện tại `ddl-auto=update`, Flyway tắt; V4 chỉ dành cho hệ thống quản lý schema bằng Flyway. Không chạy lại migration nếu Hibernate đã thêm cột. Bộ đếm NULL cũ đọc theo trạng thái hiện có.
- Chạy `npm test`, `npm run build`, `npm run test:ui` (Chrome đã cài). Chỉ responsive: `npm run test:ui -- --grep "responsive cards"`. API/WebSocket UI test là fixture cục bộ.
- Backend Java 21: `mvn test`. Persistence test dùng H2 bộ nhớ, gồm giao trực tiếp, giao một phần, giữ món đến sau, history, chống giao lặp, concurrency và rollback; không ghi vào DB vận hành.

Hướng dẫn nhân viên: [HUONG_DAN_SU_DUNG.md](../HUONG_DAN_SU_DUNG.md).

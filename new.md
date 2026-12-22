# YÊU CẦU NÂNG CẤP HỆ THỐNG POS – QR SELF-ORDERING

## 1. Vai trò và mục tiêu

Hãy đóng vai trò là Senior Full-stack Developer, Software Architect và UI/UX Designer có kinh nghiệm xây dựng hệ thống POS chuyên nghiệp dành cho nhà hàng, quán cà phê và cửa hàng đồ uống.

Tôi đang có một website POS với các chức năng quản lý và vận hành hiện tại. Tôi muốn mở rộng hệ thống bằng chức năng QR Self-Ordering, cho phép khách hàng tự quét mã QR tại bàn bằng điện thoại để xem menu, gọi món, theo dõi trạng thái đơn hàng và yêu cầu thanh toán mà không cần cài đặt ứng dụng hoặc đăng ký tài khoản.

Chức năng mới phải được tích hợp liền mạch với hệ thống POS hiện tại, đảm bảo đồng bộ dữ liệu giữa khách hàng, nhân viên phục vụ, thu ngân và bộ phận pha chế.

## 2. Yêu cầu bắt buộc trước khi triển khai

Trước khi thực hiện bất kỳ thay đổi nào, hãy:

- Phân tích toàn bộ cấu trúc source code hiện tại.
- Xác định công nghệ Frontend, Backend, Database và kiến trúc đang sử dụng.
- Kiểm tra các entity, repository, service, controller, API, component và module liên quan.
- Phân tích nghiệp vụ quản lý bàn, gọi món, pha chế, hóa đơn và thanh toán hiện tại.
- Kiểm tra cơ chế authentication, authorization và realtime đang có.
- Xác định những chức năng có thể tái sử dụng.
- Xác định những bảng dữ liệu cần bổ sung hoặc mở rộng.
- Đánh giá ảnh hưởng của chức năng mới đến các chức năng cũ.
- Lập kế hoạch triển khai theo từng giai đoạn trước khi viết code.

Nguyên tắc triển khai:

- Không tự ý thay đổi công nghệ hiện tại.
- Không xây dựng lại toàn bộ hệ thống.
- Không phá vỡ nghiệp vụ đang hoạt động.
- Không tạo API, service hoặc component trùng lặp nếu có thể tái sử dụng.
- Tuân thủ coding convention, naming convention và cấu trúc thư mục hiện tại.
- Giữ nguyên màu sắc chủ đạo, nhận diện thương hiệu và design system của website.
- Không sử dụng dữ liệu mock hoặc hardcode để thay thế nghiệp vụ thực tế.
- Mọi thay đổi database phải có migration phù hợp và bảo toàn dữ liệu cũ.
- Nếu phát hiện xung đột nghiệp vụ hoặc cần thay đổi kiến trúc lớn, phải phân tích và đề xuất giải pháp trước khi thực hiện.

## 3. Luồng nghiệp vụ tổng thể

Xây dựng luồng hoạt động như sau:

1. Nhân viên tiếp nhận khách và mở phiên phục vụ cho bàn.
2. Khách hàng quét mã QR được đặt tại bàn.
3. Hệ thống xác thực mã QR và phiên phục vụ hiện tại.
4. Khách hàng được chuyển đến giao diện menu dành riêng cho khách hàng.
5. Khách hàng lựa chọn món, số lượng, tùy chọn và ghi chú.
6. Khách hàng thêm món vào giỏ hàng.
7. Khách hàng xác nhận gửi yêu cầu gọi món.
8. Hệ thống POS nhận được yêu cầu mới theo thời gian thực.
9. Nhân viên kiểm tra và xác nhận hoặc từ chối yêu cầu.
10. Các món được xác nhận sẽ được thêm vào đơn hàng hiện tại của bàn.
11. Hệ thống chuyển món xuống bộ phận pha chế hoặc bếp.
12. Bộ phận pha chế cập nhật trạng thái xử lý món.
13. Khách hàng theo dõi trạng thái món trên điện thoại.
14. Khách hàng có thể tiếp tục gọi thêm món.
15. Khách hàng yêu cầu thanh toán.
16. Nhân viên thực hiện thanh toán bằng nghiệp vụ POS hiện tại.
17. Hệ thống đóng phiên phục vụ và vô hiệu hóa quyền gọi món của phiên cũ.
18. Bàn sẵn sàng tiếp nhận lượt khách tiếp theo.

Đơn hàng do khách tự gọi và đơn hàng do nhân viên tạo phải được xử lý thống nhất trong cùng hệ thống.

## 4. Nâng cấp module quản lý bàn và mã QR

Bổ sung chức năng quản lý QR vào màn hình quản lý bàn hiện tại.

### 4.1. Quản lý mã QR

Mỗi bàn phải có một mã QR riêng biệt, được liên kết chính xác với bàn và chi nhánh tương ứng nếu hệ thống hỗ trợ nhiều chi nhánh.

Các chức năng:

- Tự động tạo mã QR khi tạo bàn mới.
- Cho phép tạo QR cho những bàn đã tồn tại.
- Xem trước mã QR.
- Tải xuống mã QR dưới định dạng PNG hoặc SVG.
- In mã QR từng bàn.
- In hoặc tải mã QR hàng loạt.
- Sao chép đường dẫn gọi món.
- Bật/tắt chức năng QR Ordering cho từng bàn.
- Tạo lại mã QR khi cần thiết.
- Vô hiệu hóa mã QR cũ sau khi tạo lại.

### 4.2. Thiết kế mẫu QR để in

Mẫu QR cần có:

- Logo và tên cửa hàng.
- Tên hoặc số bàn nổi bật.
- Mã QR có kích thước phù hợp để camera dễ nhận diện.
- Nội dung hướng dẫn: “Quét mã QR để gọi món”.
- Nội dung phụ: “Không cần tải ứng dụng”.
- Màu sắc đồng bộ với thương hiệu hiện tại.
- Bố cục phù hợp để in và đặt trên bàn.

### 4.3. Cơ chế định danh

Không sử dụng ID bàn đơn thuần làm cơ chế xác thực.

Sử dụng QR token ngẫu nhiên, duy nhất và khó đoán.

Ví dụ đường dẫn:

`https://your-domain.com/order/{qrToken}`

Domain phải được lấy từ cấu hình môi trường, không hardcode localhost hoặc địa chỉ IP trong mã QR.

Mã QR phải được xác thực tại Backend.

Nếu mã QR không hợp lệ, bị vô hiệu hóa hoặc bàn không tồn tại, hiển thị trang thông báo thân thiện và hướng dẫn khách liên hệ nhân viên.

## 5. Quản lý phiên phục vụ – Table Session

Áp dụng mô hình QR cố định kết hợp với phiên phục vụ động.

Mỗi lượt khách sử dụng bàn phải tương ứng với một phiên phục vụ riêng.

Thông tin phiên phục vụ có thể bao gồm:

- Session ID.
- Table ID.
- Branch ID nếu có.
- Session token.
- Order ID hoặc Invoice ID.
- Thời gian bắt đầu.
- Thời gian kết thúc.
- Nhân viên mở phiên.
- Nhân viên đóng phiên.
- Trạng thái phiên.

Các trạng thái đề xuất:

- ACTIVE: Đang phục vụ.
- PAYMENT_REQUESTED: Đã yêu cầu thanh toán.
- CLOSED: Đã kết thúc.
- CANCELLED: Đã hủy.

Yêu cầu nghiệp vụ:

- Mỗi bàn chỉ có tối đa một phiên phục vụ đang hoạt động.
- Nhiều điện thoại tại cùng một bàn có thể tham gia cùng phiên.
- Mỗi điện thoại có giỏ hàng riêng trước khi gửi yêu cầu.
- Tất cả món đã được xác nhận phải thuộc đúng đơn hàng hoặc hóa đơn của phiên.
- Khách gọi thêm món không được tạo hóa đơn mới ngoài ý muốn.
- Không cho phép gửi đơn vào phiên đã đóng hoặc đã thanh toán.
- Không cho phép khách hàng cũ tiếp tục sử dụng session token của phiên trước.
- Khi thanh toán thành công, đóng phiên và vô hiệu hóa quyền truy cập của khách hàng thuộc phiên đó.
- Khi bàn chưa được mở phiên, hiển thị thông báo yêu cầu khách liên hệ nhân viên.
- Khi chuyển bàn hoặc gộp bàn, phải đồng bộ chính xác phiên phục vụ, đơn hàng và hóa đơn theo nghiệp vụ hiện tại.

Không được tạo thêm Table Session nếu hệ thống đã có mô hình tương đương. Hãy mở rộng và tái sử dụng mô hình đang có.

Lưu ý: QR cố định không chứng minh khách đang có mặt tại cửa hàng. Cần hỗ trợ cơ chế kiểm soát bổ sung như mã PIN theo phiên hoặc xác nhận của nhân viên khi cần.

## 6. Xây dựng giao diện Customer Ordering

Xây dựng một phân hệ giao diện riêng dành cho khách hàng.

Không sử dụng layout quản trị POS cho giao diện này.

### 6.1. Yêu cầu UI/UX

- Thiết kế Mobile First.
- Responsive trên điện thoại, tablet và desktop.
- Giao diện hiện đại, chuyên nghiệp, đơn giản và dễ sử dụng.
- Giữ nguyên màu sắc chủ đạo và nhận diện thương hiệu của website hiện tại.
- Ưu tiên thao tác bằng một tay trên điện thoại.
- Hạn chế số bước để hoàn thành việc gọi món.
- Không yêu cầu khách hàng đăng nhập hoặc đăng ký tài khoản.
- Không hiển thị sidebar hoặc chức năng quản trị.
- Tối ưu tốc độ tải trang và hình ảnh sản phẩm.
- Sử dụng skeleton loading khi tải dữ liệu.
- Có empty state, error state và loading state rõ ràng.
- Hỗ trợ thông báo khi mất kết nối Internet.
- Các nút thao tác chính phải dễ nhìn và dễ nhấn.
- Không lạm dụng hiệu ứng, animation hoặc popup.

### 6.2. Trang menu

Hiển thị:

- Logo cửa hàng.
- Tên cửa hàng.
- Số bàn hiện tại.
- Trạng thái phục vụ.
- Thanh tìm kiếm món.
- Danh mục món ăn, đồ uống.
- Danh mục nổi bật hoặc bán chạy nếu hệ thống có dữ liệu.
- Danh sách sản phẩm.
- Hình ảnh sản phẩm.
- Tên sản phẩm.
- Giá bán.
- Giá khuyến mãi nếu có.
- Mô tả ngắn.
- Trạng thái còn hàng hoặc hết hàng.
- Nút thêm món vào giỏ hàng.

Thanh danh mục nên có khả năng cuộn ngang và sticky khi khách hàng cuộn trang.

Hỗ trợ tìm kiếm món bằng tiếng Việt có dấu và không dấu nếu phù hợp với cơ chế tìm kiếm hiện tại.

Không cho phép khách hàng thêm món đã ngừng kinh doanh hoặc hết hàng.

### 6.3. Chi tiết sản phẩm

Khi khách chọn sản phẩm, hiển thị modal, bottom sheet hoặc trang chi tiết phù hợp với thiết bị.

Thông tin bao gồm:

- Hình ảnh sản phẩm.
- Tên món.
- Mô tả.
- Giá bán.
- Lựa chọn size.
- Topping.
- Lượng đường.
- Lượng đá.
- Các tùy chọn khác đang được hệ thống hỗ trợ.
- Số lượng.
- Ghi chú riêng cho món.
- Tổng tiền tạm tính.
- Nút thêm vào giỏ hàng.

Chỉ hiển thị những tùy chọn thực sự được cấu hình cho sản phẩm.

Không hardcode size, topping, đường hoặc đá nếu sản phẩm không hỗ trợ.

Giá tiền phải được cập nhật khi thay đổi số lượng hoặc tùy chọn.

### 6.4. Giỏ hàng

Xây dựng giỏ hàng riêng cho từng thiết bị khách hàng.

Các chức năng:

- Xem danh sách món đã chọn.
- Tăng/giảm số lượng.
- Chỉnh sửa tùy chọn.
- Chỉnh sửa ghi chú.
- Xóa món.
- Xóa toàn bộ giỏ hàng.
- Hiển thị tổng số lượng món.
- Hiển thị tổng tiền tạm tính.
- Xác nhận gửi yêu cầu gọi món.

Nếu hai món giống nhau nhưng khác size, topping hoặc ghi chú thì phải được quản lý thành các dòng riêng biệt.

Lưu giỏ hàng tạm thời theo phiên phục vụ để không bị mất khi khách tải lại trang.

Không được sử dụng lại giỏ hàng của phiên phục vụ cũ.

Bổ sung thanh giỏ hàng cố định phía dưới màn hình, hiển thị số lượng món và tổng tiền.

Khi gửi đơn:

- Hiển thị trạng thái đang xử lý.
- Vô hiệu hóa nút gửi để tránh thao tác liên tục.
- Chỉ xóa giỏ hàng sau khi Backend xác nhận đã tiếp nhận yêu cầu.
- Nếu gửi thất bại, giữ nguyên giỏ hàng.
- Hỗ trợ gửi lại an toàn, không tạo trùng yêu cầu.

### 6.5. Điều hướng dành cho khách hàng

Thiết kế bottom navigation hoặc cơ chế điều hướng tương đương gồm:

- Menu.
- Giỏ hàng.
- Món đã gọi.
- Hỗ trợ.

Số lượng món trong giỏ hàng phải được cập nhật theo thời gian thực trên giao diện.

## 7. Chức năng gửi yêu cầu gọi món

Khi khách hàng xác nhận gọi món, hệ thống tạo một Order Request gắn với phiên phục vụ hiện tại.

Thông tin yêu cầu bao gồm:

- Request ID.
- Session ID.
- Table ID.
- Nguồn gọi món.
- Danh sách sản phẩm.
- Số lượng.
- Size và các tùy chọn.
- Topping.
- Ghi chú.
- Đơn giá được Backend xác định.
- Tổng tiền.
- Thời gian gửi.
- Trạng thái yêu cầu.
- Idempotency key để chống tạo trùng.

Các trạng thái đề xuất:

- PENDING: Chờ xác nhận.
- CONFIRMED: Đã xác nhận.
- REJECTED: Đã từ chối.
- CANCELLED: Đã hủy.

Yêu cầu gọi món chưa được xác nhận không được tính vào hóa đơn chính thức và không được chuyển xuống pha chế.

Backend phải kiểm tra lại toàn bộ dữ liệu trước khi tiếp nhận và xác nhận yêu cầu:

- Mã QR.
- Phiên phục vụ.
- Trạng thái bàn.
- Sản phẩm.
- Giá bán.
- Tồn kho hoặc trạng thái còn hàng.
- Số lượng.
- Tùy chọn sản phẩm.
- Khuyến mãi nếu có.
- Quyền thực hiện thao tác.

Không tin tưởng giá tiền, tổng tiền hoặc thông tin phân quyền do Frontend gửi lên.

## 8. Nâng cấp màn hình POS dành cho nhân viên

Bổ sung khu vực “Đơn khách tự gọi” hoặc “Yêu cầu gọi món” vào giao diện POS hiện tại.

### 8.1. Thông báo đơn mới

Khi khách gửi yêu cầu:

- Hiển thị thông báo realtime.
- Phát âm thanh thông báo nếu được bật.
- Hiển thị badge số lượng yêu cầu đang chờ.
- Làm nổi bật bàn có yêu cầu mới.
- Cho phép mở nhanh chi tiết yêu cầu.
- Không yêu cầu nhân viên tải lại trang.

### 8.2. Chi tiết yêu cầu

Hiển thị đầy đủ:

- Số bàn.
- Thời gian khách gửi.
- Thời gian chờ.
- Nguồn: Khách tự order qua QR.
- Danh sách món.
- Số lượng.
- Tùy chọn và topping.
- Ghi chú.
- Tổng tiền dự kiến.
- Trạng thái yêu cầu.

Các thao tác:

- Xác nhận toàn bộ.
- Từ chối toàn bộ.
- Xác nhận một phần nếu nghiệp vụ hỗ trợ.
- Từ chối món không thể phục vụ.
- Nhập lý do từ chối.
- Xem chi tiết đơn hàng hiện tại của bàn.

Không được tự ý thay đổi món hoặc giá theo cách khiến khách hàng bị tính tiền ngoài yêu cầu đã gửi. Nếu có thay đổi đáng kể, cần thông báo và xác nhận lại với khách.

### 8.3. Xử lý khi xác nhận

Khi nhân viên xác nhận yêu cầu:

1. Kiểm tra lại trạng thái yêu cầu.
2. Kiểm tra phiên phục vụ.
3. Kiểm tra sản phẩm và giá bán.
4. Kiểm tra tồn kho nếu có.
5. Tìm đơn hàng hiện tại của bàn.
6. Tạo đơn hàng nếu phiên chưa có đơn và nghiệp vụ cho phép.
7. Thêm các món được xác nhận vào đơn hàng.
8. Cập nhật tổng tiền bằng nghiệp vụ tính tiền hiện tại.
9. Cập nhật trạng thái yêu cầu.
10. Chuyển món xuống bộ phận pha chế hoặc bếp.
11. Gửi thông báo trạng thái về điện thoại khách hàng.

Các thay đổi dữ liệu liên quan phải được thực hiện trong transaction phù hợp.

Không được xác nhận một yêu cầu nhiều lần, kể cả khi nhiều nhân viên thao tác đồng thời.

### 8.4. Cấu hình chế độ xác nhận

Bổ sung cấu hình:

- Manual Confirmation: Nhân viên xác nhận trước khi chuyển pha chế.
- Auto Confirmation: Hệ thống tự xác nhận và chuyển pha chế sau khi kiểm tra hợp lệ.

Mặc định sử dụng Manual Confirmation.

Cho phép quản trị viên thay đổi cấu hình nếu có quyền phù hợp.

## 9. Tích hợp màn hình pha chế và bếp

Tái sử dụng toàn bộ luồng pha chế hiện tại.

Đơn do khách tự gọi sau khi được xác nhận phải được xử lý giống như đơn do nhân viên tạo.

Không xây dựng một màn hình pha chế riêng chỉ dành cho QR Ordering.

Tích hợp với chức năng gom món theo nhiều bàn.

Ví dụ:

- Bàn 01 gọi 1 nước cam.
- Bàn 02 gọi 2 nước cam.
- Bàn 05 gọi 3 nước cam.

Màn hình pha chế phải hiển thị:

NƯỚC CAM – TỔNG 6 LY

Chi tiết:

- Bàn 01: 1 ly.
- Bàn 02: 2 ly.
- Bàn 05: 3 ly.

Yêu cầu gom món:

- Chỉ gom các món có cùng sản phẩm và cấu hình pha chế tương thích.
- Phân biệt size, topping, đường, đá và ghi chú ảnh hưởng đến cách chế biến.
- Không làm mất thông tin bàn và đơn hàng gốc.
- Hiển thị thời gian chờ của từng bàn.
- Ưu tiên các món có thời gian chờ lâu hơn.
- Cho phép cập nhật trạng thái từng bàn hoặc từng số lượng món.
- Hỗ trợ hoàn thành một phần số lượng.
- Không đánh dấu hoàn thành toàn bộ các bàn khi mới hoàn thành một phần.
- Không hiển thị yêu cầu chưa được nhân viên xác nhận.

Khi bộ phận pha chế cập nhật trạng thái, hệ thống phải đồng bộ về POS và giao diện khách hàng.

## 10. Theo dõi món đã gọi

Xây dựng màn hình “Món đã gọi” dành cho khách hàng.

Hiển thị:

- Các yêu cầu đang chờ xác nhận.
- Các món đã được xác nhận.
- Các món đang pha chế.
- Các món đã pha chế xong.
- Các món đã phục vụ.
- Các món bị từ chối.
- Lý do từ chối nếu có.
- Thời gian gọi món.
- Số lượng.
- Giá tiền.
- Tổng tiền đã được xác nhận.

Phân biệt rõ trạng thái yêu cầu gọi món và trạng thái xử lý món.

Các trạng thái xử lý món đề xuất:

- WAITING.
- PREPARING.
- READY.
- SERVED.
- CANCELLED.

Khách hàng có thể tiếp tục gọi thêm món mà không cần quét lại QR.

Nhiều khách trong cùng một phiên có thể xem danh sách món chung của bàn theo chính sách truy cập được cấu hình.

Không hiển thị thông tin nội bộ như giá vốn, lợi nhuận, dữ liệu nhân viên hoặc thông tin quản trị.

## 11. Gọi nhân viên và yêu cầu hỗ trợ

Bổ sung chức năng hỗ trợ dành cho khách hàng:

- Gọi nhân viên.
- Yêu cầu thanh toán.
- Yêu cầu hủy món.
- Gửi yêu cầu hỗ trợ khác.

Khi khách gửi yêu cầu:

- POS nhận thông báo realtime.
- Hiển thị số bàn.
- Hiển thị loại yêu cầu.
- Hiển thị thời gian chờ.
- Nhân viên có thể tiếp nhận và đánh dấu đã xử lý.
- Khách hàng có thể theo dõi trạng thái yêu cầu.

Các trạng thái đề xuất:

- PENDING.
- ACKNOWLEDGED.
- COMPLETED.
- CANCELLED.

Cần có cơ chế chống spam, giới hạn tần suất và tránh tạo nhiều yêu cầu giống nhau khi yêu cầu trước chưa được xử lý.

Khách hàng không được tự hủy trực tiếp những món đã được xác nhận hoặc đang pha chế. Việc hủy phải được xử lý theo nghiệp vụ và quyền hạn hiện tại của nhân viên.

## 12. Tích hợp thanh toán

Tận dụng chức năng thanh toán hiện tại của POS.

Trong giai đoạn đầu, khách hàng chỉ gửi yêu cầu thanh toán, không bắt buộc tích hợp cổng thanh toán online.

Giao diện khách hàng hiển thị:

- Danh sách món đã được xác nhận.
- Tổng tiền hàng.
- Giảm giá nếu có.
- Phụ phí và thuế nếu có.
- Tổng tiền cần thanh toán.
- Nút yêu cầu thanh toán.
- Trạng thái thanh toán.

Khi khách yêu cầu thanh toán:

- Thông báo cho nhân viên.
- Chuyển phiên sang trạng thái phù hợp.
- Tạm khóa chức năng gửi yêu cầu gọi món mới.
- Cho phép nhân viên mở lại chức năng gọi món nếu khách chưa thanh toán và muốn gọi thêm.

Trước khi thanh toán, phải xử lý hoặc từ chối các yêu cầu gọi món còn đang chờ, tránh phát sinh món sau khi chốt hóa đơn.

Khi thanh toán thành công:

- Cập nhật hóa đơn.
- Đóng phiên phục vụ.
- Vô hiệu hóa session token cũ.
- Xóa dữ liệu giỏ hàng thuộc phiên.
- Cập nhật trạng thái bàn theo nghiệp vụ hiện tại.
- Hiển thị lời cảm ơn trên giao diện khách hàng.

Không được đóng phiên nếu thanh toán thất bại hoặc chưa hoàn tất.

Thiết kế kiến trúc có khả năng mở rộng tích hợp VietQR, cổng thanh toán hoặc ví điện tử trong tương lai, nhưng không giả lập giao dịch thanh toán thành công.

## 13. Đồng bộ dữ liệu realtime

Ưu tiên tái sử dụng công nghệ realtime hiện tại của hệ thống.

Nếu chưa có, đánh giá và lựa chọn WebSocket, SSE hoặc giải pháp phù hợp với kiến trúc đang sử dụng.

Các sự kiện cần hỗ trợ:

- ORDER_REQUEST_CREATED.
- ORDER_REQUEST_CONFIRMED.
- ORDER_REQUEST_REJECTED.
- ORDER_ITEM_STATUS_UPDATED.
- SERVICE_REQUEST_CREATED.
- SERVICE_REQUEST_UPDATED.
- PRODUCT_AVAILABILITY_UPDATED.
- PAYMENT_REQUESTED.
- PAYMENT_COMPLETED.
- TABLE_SESSION_UPDATED.
- TABLE_SESSION_CLOSED.

Yêu cầu:

- POS nhận yêu cầu ngay khi khách gửi.
- Pha chế nhận món ngay sau khi được xác nhận.
- Khách hàng nhận trạng thái mới mà không cần tải lại trang.
- Tự động kết nối lại khi mất kết nối.
- Đồng bộ lại dữ liệu từ Backend sau khi kết nối lại.
- Không xử lý trùng sự kiện.
- Chỉ gửi sự kiện đến đúng đối tượng, đúng chi nhánh và đúng phiên phục vụ.
- Không phát sự kiện xác nhận thành công trước khi transaction hoàn tất.
- Có cơ chế fallback phù hợp khi kết nối realtime không khả dụng.

## 14. Thiết kế Database

Phân tích database hiện tại trước khi quyết định tạo bảng mới.

Các nhóm dữ liệu cần quản lý có thể bao gồm:

### Tables

Bổ sung nếu chưa có:

- qr_token.
- qr_enabled.
- qr_created_at.
- qr_updated_at.

### Table Sessions

Quản lý vòng đời phiên phục vụ.

### Order Requests

Quản lý từng lần khách gửi yêu cầu gọi món.

### Order Request Items

Quản lý chi tiết món trong từng yêu cầu.

### Service Requests

Quản lý yêu cầu gọi nhân viên, thanh toán và hỗ trợ.

### Orders và Order Items

Tái sử dụng bảng hiện tại và bổ sung liên kết cần thiết nếu chưa có.

Bổ sung nguồn tạo món hoặc đơn hàng:

- STAFF.
- CUSTOMER_QR.

Nguồn gọi món phải được lưu ở cấp phù hợp để một hóa đơn có thể chứa cả món do nhân viên tạo và món do khách tự gọi.

Yêu cầu database:

- Foreign key phù hợp.
- Index cho các trường thường xuyên truy vấn.
- Unique constraint cho QR token.
- Cơ chế đảm bảo mỗi bàn chỉ có một phiên đang hoạt động.
- Unique constraint phù hợp cho idempotency key.
- Audit fields.
- Transaction và locking khi cần thiết.
- Không xóa dữ liệu lịch sử tùy tiện.
- Migration tương thích với dữ liệu đang tồn tại.

Tên bảng và tên trường chỉ mang tính đề xuất. Phải điều chỉnh theo naming convention và cấu trúc database hiện tại.

## 15. Thiết kế API

Phân chia API theo đối tượng sử dụng.

### Public Customer API

- Xác thực QR.
- Tham gia phiên phục vụ.
- Lấy thông tin cửa hàng và bàn.
- Lấy danh sách danh mục.
- Lấy danh sách sản phẩm.
- Lấy chi tiết sản phẩm.
- Gửi yêu cầu gọi món.
- Xem trạng thái yêu cầu.
- Xem món đã gọi.
- Xem tổng tiền hiện tại.
- Gửi yêu cầu hỗ trợ.
- Gửi yêu cầu thanh toán.

### Internal POS API

- Tạo và quản lý QR.
- Mở và đóng phiên phục vụ.
- Lấy danh sách yêu cầu đang chờ.
- Xác nhận yêu cầu.
- Từ chối yêu cầu.
- Xử lý yêu cầu hỗ trợ.
- Cập nhật trạng thái món.
- Thực hiện thanh toán.
- Quản lý cấu hình QR Ordering.

Yêu cầu kỹ thuật:

- Tuân thủ REST API convention hiện tại.
- Tái sử dụng DTO và response structure nếu phù hợp.
- Validate request đầy đủ.
- Trả về HTTP status code chính xác.
- Thông báo lỗi rõ ràng, thân thiện bằng tiếng Việt.
- Không trả về stack trace hoặc dữ liệu nhạy cảm.
- Hỗ trợ pagination và filtering cho danh sách quản trị.
- Không expose API nội bộ cho khách hàng.

## 16. Bảo mật và chống gian lận

Đây là chức năng public nên phải đặc biệt chú trọng bảo mật.

Bắt buộc xử lý:

- QR token ngẫu nhiên, đủ mạnh và khó đoán.
- Session token có phạm vi truy cập và thời hạn phù hợp.
- Xác thực phiên phục vụ tại Backend cho mỗi thao tác quan trọng.
- Chống truy cập trái phép vào đơn hàng của bàn khác.
- Chống IDOR.
- Chống thay đổi giá sản phẩm từ Frontend.
- Chống thay đổi Table ID hoặc Session ID trái phép.
- Chống gửi yêu cầu trùng lặp.
- Rate limiting theo phiên, thiết bị hoặc IP phù hợp.
- Giới hạn số lượng món và giá trị yêu cầu theo cấu hình.
- Validate toàn bộ dữ liệu đầu vào.
- Chống XSS, SQL Injection và các lỗ hổng phổ biến.
- Cấu hình CORS và CSRF phù hợp với cơ chế xác thực.
- Phân quyền truy cập WebSocket hoặc kênh realtime.
- Không lưu token nhạy cảm vào log.
- Vô hiệu hóa token phiên cũ sau khi đóng phiên.
- Sử dụng HTTPS khi triển khai thực tế.

Khách hàng không được truy cập dữ liệu quản trị, thông tin doanh thu, tồn kho nội bộ hoặc dữ liệu của các bàn khác.

Cần phân biệt QR token cố định dùng để nhận diện bàn và session credential dùng để cấp quyền truy cập phiên.

Không coi việc quét QR cố định là bằng chứng khách hàng đang có mặt tại cửa hàng.

## 17. Xử lý các trường hợp đặc biệt

Phải phân tích và xử lý đầy đủ:

1. Nhiều khách cùng bàn gửi yêu cầu đồng thời.
2. Nhân viên và khách hàng cùng thêm món vào một hóa đơn.
3. Khách hàng nhấn nút gửi nhiều lần.
4. Khách hàng tải lại trang trong lúc gửi đơn.
5. Backend đã tạo yêu cầu nhưng Frontend bị timeout.
6. Khách hàng mất kết nối Internet.
7. Hai nhân viên cùng xác nhận một yêu cầu.
8. Sản phẩm hết hàng sau khi khách thêm vào giỏ.
9. Giá sản phẩm thay đổi trước khi xác nhận.
10. Sản phẩm bị ngừng kinh doanh.
11. Khách gọi thêm món trong lúc pha chế.
12. Khách gọi món trong lúc thanh toán.
13. Khách hàng cũ vẫn mở trang sau khi rời quán.
14. Bàn đã thanh toán nhưng khách tiếp tục gửi yêu cầu.
15. Khách chụp mã QR và sử dụng từ xa.
16. Nhân viên chuyển bàn.
17. Nhân viên gộp hoặc tách bàn.
18. Nhân viên hủy đơn.
19. Nhân viên từ chối một phần yêu cầu.
20. Bộ phận pha chế hoàn thành một phần số lượng.
21. QR bị vô hiệu hóa hoặc được tạo lại.
22. Hệ thống realtime bị mất kết nối.
23. Hệ thống Backend khởi động lại.
24. Thanh toán thất bại hoặc bị gián đoạn.
25. Khách mở nhiều tab trình duyệt.
26. Các yêu cầu đến sai thứ tự hoặc bị gửi lại.
27. Hai nhân viên đồng thời mở phiên cho cùng một bàn.

Không được làm mất dữ liệu, tạo trùng hóa đơn, tạo trùng món hoặc tính sai tổng tiền trong các trường hợp trên.

## 18. Thống kê và báo cáo

Nếu hệ thống đã có module báo cáo, mở rộng để hỗ trợ:

- Số lượng yêu cầu qua QR.
- Số lượng yêu cầu được xác nhận.
- Số lượng yêu cầu bị từ chối.
- Doanh thu từ món khách tự gọi.
- Doanh thu từ món nhân viên tạo.
- Tỷ lệ sử dụng QR Ordering.
- Thời gian trung bình xác nhận yêu cầu.
- Thời gian trung bình pha chế.
- Các món được gọi nhiều qua QR.

Tái sử dụng dữ liệu thực tế và cơ chế báo cáo hiện tại.

Không tính yêu cầu chưa được xác nhận hoặc hóa đơn chưa thanh toán vào doanh thu thực nhận.

## 19. Cấu hình hệ thống

Bổ sung nhóm cấu hình QR Ordering nếu phù hợp với hệ thống hiện tại:

- Bật/tắt QR Ordering toàn hệ thống.
- Bật/tắt theo chi nhánh.
- Bật/tắt theo bàn.
- Chế độ xác nhận thủ công hoặc tự động.
- Bật/tắt âm thanh thông báo.
- Cho phép khách gọi thêm món.
- Cho phép khách xem tổng hóa đơn.
- Cho phép khách gọi nhân viên.
- Cho phép khách yêu cầu thanh toán.
- Giới hạn số lượng món mỗi lần gửi.
- Giới hạn tần suất gửi yêu cầu.
- Cấu hình thời hạn session token.
- Cấu hình mã xác nhận phiên nếu cần.

Chỉ người dùng có quyền phù hợp mới được thay đổi cấu hình.

## 20. Yêu cầu triển khai thực tế

Đảm bảo khách hàng có thể truy cập website bằng điện thoại cá nhân.

- Không sử dụng localhost trong QR khi triển khai thực tế.
- Cấu hình public domain và HTTPS.
- Đảm bảo Frontend và Backend có thể giao tiếp từ thiết bị khách hàng.
- Không public trực tiếp database hoặc các cổng quản trị.
- Cấu hình reverse proxy nếu cần.
- Đảm bảo WebSocket hoặc SSE hoạt động qua môi trường production.
- Kiểm tra truy cập bằng Wi-Fi cửa hàng và mạng di động.
- Cấu hình biến môi trường cho development, staging và production.
- Không hardcode domain, secret hoặc thông tin kết nối.

## 21. Kiểm thử và tiêu chí nghiệm thu

Viết unit test, integration test và end-to-end test phù hợp với kiến trúc hiện tại.

Các tiêu chí nghiệm thu bắt buộc:

- Quét QR đúng bàn và đúng chi nhánh.
- QR không hợp lệ bị từ chối.
- Khách không cần đăng nhập để xem menu và gọi món trong phiên hợp lệ.
- Giao diện hoạt động tốt trên điện thoại Android và iOS.
- Khách có thể chọn món, tùy chọn và ghi chú.
- Giá tiền được tính chính xác tại Backend.
- Nhân viên nhận yêu cầu mà không cần tải lại trang.
- Yêu cầu chưa xác nhận không được tính tiền.
- Xác nhận yêu cầu không tạo trùng món.
- Nhiều điện thoại cùng bàn sử dụng chung hóa đơn.
- Khách gọi thêm món không tạo hóa đơn mới ngoài ý muốn.
- Món được chuyển đúng xuống pha chế.
- Gom món đúng số lượng và đúng cấu hình.
- Trạng thái món được đồng bộ về khách hàng.
- Khách có thể gọi nhân viên và yêu cầu thanh toán.
- Thanh toán thành công đóng đúng phiên.
- Phiên cũ không thể tiếp tục gọi món.
- Không truy cập trái phép dữ liệu bàn khác.
- Không phát sinh lỗi hồi quy ở các chức năng POS hiện tại.
- Không có lỗi nghiêm trọng khi build, lint hoặc chạy ứng
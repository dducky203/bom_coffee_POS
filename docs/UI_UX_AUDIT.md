# Rà soát UI/UX POS

## Phạm vi và dữ liệu hiện có

Giao diện dùng React, Tailwind và bộ màu nâu cà phê trong `src/index.css`/`tailwind.config.js`. Các màn hiện có: sơ đồ bàn, order và thanh toán, KDS, giờ Bi-a, lịch sử, báo cáo, món và giá, quản lý bàn, nhân viên. Bàn có thể có khu vực (`zone`); sơ đồ bàn chỉ hiện bộ lọc này khi dữ liệu thực có khu vực. Không có dữ liệu chi nhánh, ca làm việc, tồn kho, tầng, giảm giá hoặc trạng thái chờ thanh toán trong API hiện tại. Giao diện không tự tạo dữ liệu thay cho các mục này.

KDS hiện nhận món tự động khi order được gửi và phục vụ xác nhận đã giao trên Order. Việc gom món, trạng thái và nút hủy giữ nguyên theo nghiệp vụ đã triển khai.

## Ưu tiên và thay đổi đã thực hiện

| Ưu tiên | Trước | Sau |
| --- | --- | --- |
| 1 · POS | Thẻ món là `div` chỉ thao tác bằng chuột, nhãn “HOT” hiện chỉ vì món có tùy chọn, lưới cột cứng | Thẻ là nút có tên truy cập, bỏ nhãn sai nghĩa, ảnh tải khi cần, lưới tự lấp theo chiều rộng thực |
| 1 · Giỏ/thu tiền | Nút tăng giảm nhỏ; khu tổng và thanh toán dễ vượt chiều cao trên tablet/điện thoại | Vùng chạm tối thiểu 44px, tổng tiền nổi bật, vùng tổng/thu tiền cuộn riêng khi màn hình thấp |
| 1 · Bàn | Chỉ lọc loại bàn, lưới cột cứng | Tìm bàn, lọc trạng thái và khu vực khi có dữ liệu, lưới co giãn và hiển thị lỗi kèm thử lại |
| 1 · KDS | Tải và lỗi chỉ là dòng chữ | Skeleton khi tải; lỗi có nút thử lại. Thẻ món và thao tác hủy giữ nguyên nghiệp vụ |
| 2 · Điều hướng | Thanh bên desktop cố định rộng; hiệu ứng gradient/scale nhiều | Có nút thu gọn, nhớ lựa chọn, nhãn và trạng thái trang đang chọn; dùng nền màu chủ đạo rõ ràng |
| 2 · Báo cáo | Thẻ chỉ số trang trí lớn, nhiều gradient; bộ lọc ngày chật ở mobile | Thẻ chỉ số gọn, màu biểu đồ bớt phân tán, bộ lọc tự xuống dòng và đủ vùng chạm |
| 2 · Quản trị | Kích thước điều khiển/phân trang và đầu bảng thiếu nhất quán | Quy tắc focus/disabled chung, đầu bảng cố định trong vùng cuộn, bộ lọc và phân trang lịch sử tối thiểu 44px |
| 2 · Hiệu năng | Mọi màn hình nằm trong gói JavaScript đầu tiên | Tải mã từng màn khi được mở, giữ thanh điều hướng hiển thị trong lúc tải |

Build production trước thay đổi đóng khoảng 1,02 MB JavaScript vào gói đầu. Sau khi tách màn, gói đầu khoảng 424 KB; trang báo cáo được tải riêng khi mở. Kích thước đo trên bản build hiện tại, có thể thay đổi khi source tiếp tục phát triển.

## Design system

- **Primary:** giữ `--brand-600` và thang màu Bom Coffee hiện tại.
- **Secondary:** màu caramel đã có trong dark theme; dùng thêm xanh lá, hổ phách, đỏ và xanh lam cho thành công, cảnh báo, lỗi và thông tin.
- **Khoảng cách:** sử dụng các mức Tailwind theo bội số 4px; vùng thao tác chính tối thiểu 44px.
- **Tương tác:** viền focus rõ khi dùng bàn phím, nút disabled có trạng thái nhất quán; chuyển động nhẹ 200ms và tắt theo `prefers-reduced-motion`.
- **Thành phần:** `Button`, `Badge`, `LoadingPage` và lớp `pos-touch` dùng chung. Bảng dữ liệu dùng số có độ rộng ổn định và đầu bảng cố định khi cuộn trong vùng chứa.

## File giao diện đã chỉnh và lý do

- `src/index.css`: token trạng thái, focus, bảng dữ liệu, kích thước chạm và giảm chuyển động.
- `src/shared/components/Button.jsx`, `Badge.jsx`, `Loading.jsx`: chuẩn hóa kích thước, màu dark mode và loading ít gây xao nhãng.
- `src/app/Layout.jsx`, `src/app/router.jsx`: thu gọn sidebar, tăng diện tích làm việc, giảm khoảng đệm màn Order và tải mã màn hình theo nhu cầu.
- `src/features/order/components/ProductList.jsx`, `OrderCart.jsx`, `OrderPage.jsx`: lưới món linh hoạt, nút chọn món truy cập được, giỏ và thanh toán dễ chạm hơn.
- `src/features/order/TableMapPage.jsx`: tìm/lọc bàn, skeleton, retry và lưới theo chiều rộng.
- `src/features/kds/KdsPage.jsx`: trạng thái tải và lỗi rõ ràng.
- `src/features/report/DashboardPage.jsx`, `components/DashboardHeader.jsx`, `components/DashboardStats.jsx`: màu, chỉ số và bộ lọc gọn hơn.
- `src/features/menu/MenuPage.jsx`, `src/features/table/TablesAdminPage.jsx`, `src/features/staff/StaffPage.jsx`, `src/features/history/HistoryPage.jsx`: bảng quản trị có chiều rộng tối thiểu trong vùng cuộn, nút hành động/bộ lọc/phân trang đủ vùng chạm, tương phản dark mode tốt hơn.
- `tests/ui/order-options.spec.js`: kiểm tra bố cục POS và sơ đồ bàn ở kích thước điện thoại, tablet, laptop, Full HD; kiểm tra các trang quản trị ở mobile/desktop không lỗi console và không cuộn ngang toàn trang.

## Giới hạn cần quyết định nghiệp vụ hoặc dữ liệu

- Muốn hiển thị số món, tổng tiền và thời gian phục vụ trên từng thẻ bàn cần API bảng trả các thông tin đó hoặc truy vấn tổng hợp riêng. Hiện chỉ hiển thị trạng thái/tên/sức chứa đang có.
- Lọc theo tầng, hiển thị chi nhánh và ca làm việc, tồn kho hoặc giảm giá cần trường dữ liệu và nghiệp vụ tương ứng. Khu vực bàn đã được lọc bằng `zone` hiện có.
- Các bảng lịch sử/quản trị nhiều cột tiếp tục cuộn ngang **bên trong bảng** trên điện thoại để giữ nội dung và chức năng; trang tổng thể không cuộn ngang.
- Trạng thái KDS theo quy trình tự nhận hiện tại, không thêm nút “Bắt đầu”/“Xong” chỉ để đáp ứng hình thức.

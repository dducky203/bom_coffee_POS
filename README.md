# ☕ BOM COFFEE - Hệ Thống POS & Quản Lý Quán Cà Phê & Bàn Bi-a

Hệ thống quản lý bán hàng (POS - Point of Sale), theo dõi giờ chơi Bi-a, màn hình pha chế KDS (Kitchen Display System) thông minh tích hợp giọng nói tiếng Việt và báo cáo doanh thu đa chiều dành cho quán Cà phê & Câu lạc bộ Bi-a.

---

## 🚀 Tính Năng Nổi Bật

### 🖥️ 1. Sơ Đồ Bàn & Đặt Món (POS Order)
- **Hỗ trợ 2 loại bàn**: Bàn nước (DRINK) và Bàn Bi-a (BILLIARD).
- **Trạng thái bàn Realtime**: Trống (`EMPTY`), Đang phục vụ (`SERVING`), Đặt trước (`RESERVED`).
- **Thanh tìm kiếm & lọc danh mục**: Lọc nhanh món ăn / nước uống theo danh mục (Cà phê, Trà, Sữa chua, Đá xay...) kèm số lượng món.
- **Tùy chỉnh món nước (Drink Options)**:
  - Chọn lượng đá: 0%, 30%, 50%, 70%, 100%.
  - Chọn lượng đường: 0%, 30%, 50%, 70%, 100%.
  - Chọn Topping đi kèm (Trân châu, Khúc bạch, Thạch...).
  - Ghi chú riêng cho từng món.

### 🎱 2. Quản Lý Giờ Chơi Bi-a & Giá Giờ (Billiard Management)
- **Bắt đầu / Kết thúc tính giờ**: Theo dõi thời gian chơi chính xác theo từng giây.
- **Tự động tính tiền giờ**: Áp dụng cấu hình bảng giá bi-a theo giờ/khung giờ.
- **Hỗ trợ chơi nhiều phiên**: Lưu lịch sử các phiên chơi bi-a đã kết thúc trong cùng một đơn hàng.

### 👨‍🍳 3. Màn Hình Pha Chế KDS (Kitchen Display System) & Giọng Đọc Tiếng Việt
- **Theo món / Theo bàn**: mặc định gom theo ID món, cộng số lượng giữa các bàn kể cả khác topping hoặc yêu cầu pha chế; size, nóng/lạnh, đá, đường, topping và ghi chú hiển thị riêng từng dòng, luôn giữ chi tiết bàn, đơn và lượt gọi.
- **Hàng đợi làm việc `/kds`**: món được tự động nhận ngay khi nhân viên gửi order. Pha chế chỉ xem tổng số lượng, bàn và yêu cầu riêng; mỗi dòng chỉ có **Hủy món**, không cần bấm nhận/xong. Nhân viên phục vụ xác nhận **Đã giao** trên màn Order để món rời KDS; không tự hoàn thành theo thời gian.
- **Thanh toán & trả bàn**: tự hủy số món chưa xác nhận đã giao, trừ đúng phần đó trước khi thu tiền và đưa vào lịch sử hủy. Phần đã giao vẫn tính tiền. Luồng **Gửi & thanh toán** trả trước vẫn giữ món để pha.
- **Lịch sử pha chế `/kds/history`**: màn riêng, mở bằng nút **Lịch sử** trên KDS; lọc khoảng ngày, trạng thái đã xong/đã phục vụ/đã hủy, tìm món/bàn/mã đơn và phân trang. Chỉ xem, không thao tác nhận/xong/hủy tại đây. **Ra món** thực hiện ở màn Order của phục vụ.
- **Đồng bộ realtime**: WebSocket, tải lại sau kết nối lại và polling dự phòng; kiểm tra phiên bản để tránh giao/hủy trùng. Món gọi thêm tự cộng vào nhóm nhưng giữ dòng và thời gian riêng.
- **Thẻ rõ ràng**: khoảng cách 20–24px, nền hàng đợi riêng, tổng số lượng nổi bật, từng bàn nằm trong khung riêng. Tìm món/bàn/mã đơn, cảnh báo chờ lâu trong **Tùy chọn** (mặc định 10 phút).
- **Âm thanh**: thông báo số món mới, ví dụ *"Có thêm 3 món cần pha chế"*. Bật/tắt và lưu lựa chọn trên thiết bị. Không tự nhắc lại mỗi 2 phút.
- Chi tiết vận hành, dữ liệu và triển khai: [Hướng dẫn nâng cấp KDS](docs/KDS_UPGRADE.md).

### 💳 4. Thanh Toán & Giải Phóng Bàn (Payment & Table Release)
- **Hình thức thanh toán**: Trả trước (`BEFORE`) hoặc Trả sau (`AFTER`).
- **Phương thức thanh toán**:
  - Tiền mặt (`CASH`).
  - Chuyển khoản (`BANK_TRANSFER`): Tích hợp mã **VietQR** tự động tạo theo số tiền + tên bàn & thông tin chuyển khoản ngân hàng.
- **Tính năng Trả bàn (Set bàn trống)**: Cho phép trả bàn giải phóng về trạng thái *Trống* ngay cả khi khách trả trước hay sau khi dùng xong.

### 📊 5. Báo Cáo Doanh Thu Đa Chiều (Revenue Analytics Dashboard)
Tích hợp 5 loại biểu đồ tương tác (**Recharts**):
- **Biểu đồ vùng (Area Chart)**: Xu hướng doanh thu theo ngày / khoảng thời gian.
- **Biểu đồ cột Top 10 Món**: Thống kê sản phẩm bán chạy nhất.
- **Biểu đồ tròn (Donut Chart)**: Tỷ lệ doanh thu theo phương thức thanh toán (Tiền mặt, Chuyển khoản, Thẻ).
- **Biểu đồ cột Doanh thu Nhân viên**: Theo dõi hiệu suất bán hàng của từng nhân viên.
- **Biểu đồ cột Cơ cấu Dịch vụ**: So sánh doanh thu tiền nước vs tiền giờ bi-a.

### 📜 6. Lịch Sử Đơn Hàng & Xem Chi Tiết
- **Bộ lọc đa năng**: Lọc từ ngày - đến ngày, lọc theo bàn, loại bàn (Cà phê/Bi-a), nhân viên, trạng thái, phương thức thanh toán, đơn gọi thêm.
- **Chi tiết đơn hàng**: Xem lại đầy đủ các món đã gọi, tiền giờ bi-a, mã giảm giá, thời gian tạo/đóng và nhân viên phụ trách.

### 📱 7. Giao Diện Responsive & Dark Mode
- **KDS trên điện thoại/tablet**: ô tìm kiếm đủ chiều ngang trên điện thoại; tùy chọn thu gọn; thẻ món tự chia cột theo chiều rộng thực tế. Nút nhận/xong tối thiểu 48px, nút công cụ tối thiểu 44px; hỗ trợ cuộn khi xoay ngang màn hình thấp.
- **Hoàn thành một phần**: bảng trượt từ dưới trên điện thoại dọc, hộp thoại trên tablet; danh sách bàn cuộn riêng, nút xác nhận luôn ở cuối hộp thoại. Ô nhập số dùng bàn phím số và chữ 16px; chừa vùng an toàn cho màn hình có tai thỏ/thanh Home.
- **Điều hướng Mobile thông minh**: Thanh bottom nav ưu tiên các mục vận hành chính (Sơ đồ bàn, Pha chế KDS, Lịch sử đơn) + Nút **"Khác"** mở bảng slide-up drawer cho các mục quản lý.
- **Giao diện Tối (Dark Mode)**: Tối ưu cho mắt nhân viên làm việc ca đêm.

---

## 🛠️ Công Nghệ Sử Dụng

### Frontend
- **Core**: React 18, Vite.
- **Styling**: Tailwind CSS, Vanilla CSS, Custom Animations.
- **State Management & Data Fetching**: TanStack React Query v5, Zustand / Local Storage.
- **Icons & Charts**: Lucide React, Recharts.
- **Audio & Speech**: Web Audio API, Web SpeechSynthesis API.

### Backend
- **Core**: Java 17+, Spring Boot 3.
- **Security**: Spring Security, JWT (JSON Web Token) Authentication.
- **Database & ORM**: Spring Data JPA, H2 Database / MySQL.
- **Build Tool**: Apache Maven.

---

## 📦 Cài Đặt & Khởi Chạy

### Yêu Cầu Hệ Thống
- **Node.js**: `18.x` trở lên.
- **Java JDK**: `17` trở lên.
- **Maven**: `3.8+` (hoặc sử dụng `./mvnw` đính kèm).

---

### 1. Khởi Chạy Backend (Spring Boot)

```bash
# 1. Di chuyển vào thư mục backend
cd backend

# 2. Biên dịch và chạy ứng dụng Spring Boot
./mvnw spring-boot:run
# (Hoặc trên Windows Command Prompt: mvnw.cmd spring-boot:run)
```
Backend sẽ khởi chạy tại port `8080` (API endpoint: `http://localhost:8080/api/v1`).

---

### 2. Khởi Chạy Frontend (React + Vite)

```bash
# 1. Mở terminal tại thư mục gốc của dự án
cd bom_coffee_POS-main

# 2. Cài đặt các gói phụ thuộc (Dependencies)
npm install

# 3. Chạy môi trường phát triển (Development Mode)
npm run dev
```
Frontend sẽ khởi chạy tại: `http://localhost:5173`.

### 3. Build APK Android để cài thử

Cài Node.js 22 trở lên, JDK 21 và Android SDK 36. Chạy các lệnh sau trong PowerShell ở thư mục gốc.

```powershell
npm ci
npm run android:sync
.\android\gradlew.bat -p android assembleDebug
```

APK nằm ở `android/app/build/outputs/apk/debug/app-debug.apk`. Bản Android dùng cấu hình máy chủ trong `.env.android` và tên miền đã được backend cho phép trong `capacitor.config.json`. Khách quét QR vẫn vào trang web công khai.

---

## 📁 Cấu Trúc Dự Án

```
bom_coffee_POS-main/
├── backend/                        # Nguồn ứng dụng Spring Boot Backend
│   ├── src/main/java/com/bomcoffee/pos/
│   │   ├── auth/                   # Controller & JWT Security
│   │   ├── billiard/               # Quản lý giờ chơi & giá bi-a
│   │   ├── category/               # Quản lý danh mục
│   │   ├── kds/                    # API màn hình pha chế KDS
│   │   ├── order/                  # Quản lý đơn hàng & thanh toán
│   │   ├── product/                # Quản lý món ăn & nước uống
│   │   ├── report/                 # Báo cáo doanh thu
│   │   ├── table/                  # Quản lý bàn & trạng thái
│   │   └── user/                   # Quản lý tài khoản & nhân viên
│   └── pom.xml
├── src/                            # Nguồn ứng dụng React Frontend
│   ├── app/                        # Layout, Router & Zustand Store
│   ├── features/                   # Tính năng theo module
│   │   ├── billiard/               # Quản lý bàn bi-a & cấu hình giá
│   │   ├── history/                # Lịch sử đơn & chi tiết đơn
│   │   ├── kds/                    # Màn hình pha chế KDS
│   │   ├── menu/                   # Quản lý thực đơn món nước
│   │   ├── order/                  # Sơ đồ bàn, POS Order & Drink Options
│   │   ├── report/                 # Dashboard báo cáo doanh thu & biểu đồ
│   │   └── staff/                  # Quản lý nhân viên
│   ├── shared/                     # Components, API client & Utilities
│   │   ├── components/             # Button, Card, Modal, Toggle, Loading...
│   │   └── lib/                    # api.js, audioService.js, utils.js
│   ├── index.css
│   └── main.jsx
├── HUONG_DAN_SU_DUNG.md            # Tài liệu hướng dẫn sử dụng & quy trình hệ thống
├── index.html
├── package.json
├── tailwind.config.js
└── vite.config.js
```

---

## 📖 Tài Liệu Hướng Dẫn Sử Dụng
Chi tiết quy trình vận hành và hướng dẫn từng bước cho các bộ phận (Phục vụ, Thu ngân, Pha chế, Quản lý) vui lòng tham khảo file:  
👉 **[HUONG_DAN_SU_DUNG.md](file:///d:/bom_coffee_POS-main/HUONG_DAN_SU_DUNG.md)**

---

## 📝 License
Phát triển cho **Bom Coffee POS & Billiards System**.

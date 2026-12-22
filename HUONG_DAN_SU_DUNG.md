# 📖 HƯỚNG DẪN SỬ DỤNG VÀ QUY TRÌNH HỆ THỐNG BOM COFFEE & BILLIARDS

Tài liệu chi tiết quy trình vận hành và hướng dẫn thao tác từng bước cho các bộ phận (Phục vụ, Pha chế, Thu ngân, Quản lý) trên Hệ thống BOM Coffee POS.

---

## 📋 MỤC LỤC

1. [Tổng Quan Quy Trình Vận Hành Hệ Thống](#1-tổng-quan-quy-trình-vận-hành-hệ-thống)
2. [Phân Quyền Người Dùng (Role-Based Access)](#2-phân-quyền-người-dùng-role-based-access)
3. [Quy Trình 1: Phục Vụ Bàn, Mang Về & Đặt Món](#3-quy-trình-1-phục-vụ-bàn-mang-về--đặt-món)
4. [Quy Trình 2: Pha Chế KDS & Thông Báo Giọng Nói](#4-quy-trình-2-pha-chế-kds--thông-báo-giọng-nói)
5. [Quy Trình 3: Quản Lý Bàn Bi-a & Tính Tiền Giờ](#5-quy-trình-3-quản-lý-bàn-bi-a--tính-tiền-giờ)
6. [Quy Trình 4: Thanh Toán, Trả Bàn, Hủy Món & Hủy Đơn](#6-quy-trình-4-thanh-toán-trả-bàn-hủy-món--hủy-đơn)
7. [Quy Trình 5: Tra Cứu Lịch Sử Đơn Hàng](#7-quy-trình-5-tra-cứu-lịch-sử-đơn-hàng)
8. [Quy Trình 6: Báo Cáo Doanh Thu & Biểu Đồ Thống Kê](#8-quy-trình-6-báo-cáo-doanh-thu--biểu-đồ-thống-kê)
9. [Quy Trình 7: Quản Lý Menu, Giá Bi-a, Bàn & Nhân Viên](#9-quy-trình-7-quản-lý-menu-giá-bi-a-bàn--nhân-viên)
10. [Đăng Nhập & Phiên Làm Việc](#10-đăng-nhập--phiên-làm-việc)

---

## 1. TỔNG QUAN QUY TRÌNH VẬN HÀNH HỆ THỐNG

Sơ đồ tổng thể luồng hoạt động từ khi khách vào quán cho đến khi hoàn tất thanh toán / hủy đơn và trả bàn:

```mermaid
flowchart TD
    A[Khách đến quán] --> B{Loại dịch vụ}
    
    B -->|Uống tại bàn| C[Mở bàn trên Sơ đồ bàn]
    B -->|Mang về| C2[Chọn thẻ Order mang về]
    B -->|Chơi Bi-a| D[Bắt đầu tính giờ — Sơ đồ bàn / Giờ Bi-a / Order]
    
    C --> E[Chọn món & Tùy chỉnh Đá/Đường/Topping]
    C2 --> E
    D --> E
    
    E --> F{Hình thức thanh toán}
    
    F -->|Trả trước| G[Gửi & Thanh toán]
    F -->|Trả sau| H[Gửi Order — Trả sau]
    
    G --> I[KDS: gom theo món, thông báo món mới]
    H --> I
    
    I --> J{Pha chế}
    J -->|Làm được| K[Tự nhận món → Pha chế không cần bấm màn hình]
    J -->|Hết hàng| X1[Hủy món trên Order hoặc KDS]
    X1 --> E2[Khách order món khác]
    E2 --> I
    
    K --> L[Phục vụ: Xác nhận Đã giao trên Order]
    
    L --> M{Khách ra về}
    
    M -->|Thanh toán| N[Thu ngân: Tiền mặt / Chuyển khoản]
    N --> O[Thanh toán & trả bàn]
    
    M -->|Trả trước| P[Nhân viên bấm Trả bàn]
    
    M -->|Khách về / hủy cả đơn| X2[Tùy chọn ⋯ → Hủy cả đơn]
    X2 --> Q
    
    O --> Q[Bàn trống / sẵn sàng đơn mang về mới]
    P --> Q
```

---

## 2. PHÂN QUYỀN NGƯỜI DÙNG (ROLE-BASED ACCESS)

Hệ thống hỗ trợ 4 vai trò chính:

| Chức năng | Quản trị (`ADMIN`) | Thu ngân (`CASHIER`) | Phục vụ (`WAITER`) | Pha chế (`BARTENDER`) |
| :--- | :---: | :---: | :---: | :---: |
| **Sơ đồ bàn, Order, Mang về** | ✅ | ✅ | ✅ | ❌ |
| **Giờ Bi-a (`/billiard`) & tính giờ** | ✅ | ✅ | ✅ | ❌ |
| **Màn hình Pha chế KDS** | ✅ | ✅ | ✅ | ✅ |
| **Hủy món / Hủy đơn** | ✅ | ✅ | ✅* | ✅** |
| **Thanh toán & Trả bàn** | ✅ | ✅ | ✅* | ❌ |
| **Lịch sử đơn hàng** | ✅ | ✅ | ❌ | ❌ |
| **Lịch sử pha chế (trong KDS)** | ✅ | ✅ | ✅ | ✅ |
| **Báo cáo doanh thu** | ✅ | ❌ | ❌ | ❌ |
| **Menu, Giá bi-a, Bàn, Nhân viên** | ✅ | ❌ | ❌ | ❌ |

> \* Phục vụ thao tác trên màn Order khi được phân công.  
> \*\* Pha chế chỉ **hủy món** trên KDS (hết hàng); không hủy cả đơn.

---

## 3. QUY TRÌNH 1: PHỤC VỤ BÀN, MANG VỀ & ĐẶT MÓN

### Bước 1: Mở Bàn / Order Mang Về Tại Sơ Đồ Bàn

1. Truy cập **Sơ đồ bàn** (trang chủ `/`).
2. Lọc nhanh: **Tất cả** / **Bàn nước** / **Bàn Bi-a**.
3. Quan sát trạng thái:
   - **Trống** (nền sáng): sẵn sàng đón khách.
   - **Đang phục vụ** (nền đậm): bàn đang có đơn mở.
   - **Đặt trước** (nền vàng): bàn đã được giữ chỗ.

#### Order mang về

- Thẻ **Order mang về** nằm đầu lưới (cùng nhóm bàn nước), màu xanh, biểu tượng túi.
- Chỉ hiện khi lọc **Tất cả** hoặc **Bàn nước**.
- Hệ thống dùng **một bàn nước** tên đúng `Mang về` (type `DRINK`) — không cần loại bàn riêng.
- Trạng thái thẻ:
  - **Tạo đơn mới**: chưa có đơn mở.
  - **Đang có đơn**: đang phục vụ / có order chưa đóng.
- Nhấp thẻ để xem các đơn mang về đang mở, hoặc chọn **Tạo đơn mang về**. Nhập tên khách trước khi gửi món. Mỗi lượt tạo mới có mã đơn riêng, kể cả khi hai khách cùng tên.
- Chọn đúng tên và mã đơn trong danh sách để gọi thêm món, xác nhận đã giao, thanh toán hoặc hủy. Bạn có thể tạo đơn cho khách tiếp theo khi đơn trước vẫn đang mở. Đơn trả trước vẫn hiện trong danh sách cần xử lý cho đến khi giao đủ món.

> 💡 Nếu chưa thấy thẻ mang về: Admin tạo bàn tên **`Mang về`**, loại **Bàn nước** tại **Quản lý bàn** (`/tables`), hoặc chạy SQL:
>
> ```sql
> INSERT INTO restaurant_tables (zone_id, name, type, status, capacity, is_active)
> VALUES (1, 'Mang về', 'DRINK', 'EMPTY', 0, 1);
> ```

### Bước 2: Chọn Món & Tùy Chỉnh

1. Tìm kiếm hoặc lọc theo danh mục (Tất cả, Cà phê, Trà sữa…).
2. Nhấp món → popup **Tùy chọn món**:
   - Số lượng (`+` / `-`)
   - Mức đá / đường (`0%`, `50%`, `100%`)
   - **Size**: dropdown của hệ thống gồm S/M/L, mặc định **L**; chọn **Không chọn** nếu không cần ghi size.
   - **Nóng / lạnh**: dropdown **Không chọn / Nóng / Lạnh**, mặc định không chọn. Cả hai mục đều không bắt buộc, không cộng phụ phí; món không có tùy chọn đồ uống không tự nhận size L.
   - Topping (nếu có)
   - Ghi chú thêm (ví dụ: *ít ngọt, bỏ ly mang về*)
3. Nhấn **Thêm vào giỏ hàng**.

### Bước 3: Gửi Order Xuống Pha Chế

1. Kiểm tra giỏ hàng (bên phải / drawer trên mobile).
2. (Tùy chọn) Nhập tên khách / chủ bàn.
3. Chọn hình thức:
   - **Trả sau** → **`Gửi order — trả sau`**: đơn xuống KDS, bàn giữ trạng thái đang phục vụ.
   - **Trả trước** → chọn Tiền mặt / Chuyển khoản → **`Gửi & thanh toán`**.

> 💡 Trên máy tính có thể **Ẩn giỏ hàng** để xem menu rộng hơn.  
> 💡 Món đã gửi bếp hiện ở khối **Món đã gửi bếp** — có thể **Ra món** khi bưng ra bàn, hoặc **hủy món** nếu hết hàng (xem mục 6).

---

## 4. QUY TRÌNH 2: PHA CHẾ KDS & THÔNG BÁO GIỌNG NÓI

Màn hình KDS (`/kds`) dành cho quầy pha chế (và các role được phép xem). Dùng được trên điện thoại, tablet và máy tính. Chỉ hiện món đã được nhân viên **gửi order** và còn chờ/đang pha. Giỏ hàng chưa gửi không hiện; món đã xong toàn bộ, đã phục vụ hoặc đã hủy không nằm ở đây. Khi không còn việc, màn hình hiển thị **Chưa có món cần pha chế**.

### 🔊 1. Thông Báo Giọng Nói & Âm Thanh

- Khi có món mới, màn hình tự nhận và hiện thông báo. Nếu bật âm thanh, KDS phát chuông rồi đọc tên bàn, số lượng, tên món và ghi chú pha chế của từng đơn mới.
- **Bật/Tắt âm thanh**: nút loa ở góc trên phải; lựa chọn được lưu trên thiết bị. Nếu trình duyệt chặn âm thanh tự phát, chạm vào màn KDS một lần để cho phép phát âm.
- Nếu 3 phút không có đơn mới và KDS vẫn còn món cần làm, hệ thống phát chuông rồi đọc lại toàn bộ hàng đợi theo thứ tự đơn/bàn, gồm số lượng, tên món và ghi chú. Lời nhắc lặp lại sau mỗi 3 phút không có đơn mới; đơn mới đặt lại thời gian chờ. Tắt âm thanh sẽ tắt cả lời nhắc.
- Món chờ quá lâu có viền và nhãn cảnh báo. Mở **Tùy chọn → Cảnh báo sau** để chọn 1–120 phút (mặc định 10 phút).
- Thời gian gọi món trên KDS hiển thị theo giờ Việt Nam; món vừa gửi bắt đầu ở 0–1 phút chờ, không cộng lệch 7 giờ từ mốc UTC của cơ sở dữ liệu.

### 📋 2. Xử Lý Đơn

1. Món được **nhận tự động ngay khi nhân viên gửi order**. Pha chế không cần bấm nhận, xong hay xong một phần; chỉ thao tác nếu cần **Hủy món**.
2. Mặc định xem **Theo món**: cùng ID món được gom vào một thẻ dù khác topping. Ví dụ 1 cà phê thường và 1 cà phê thêm kem muối hiện **Tổng cần làm: 2 món**. Mỗi bàn có khung riêng với số lượng, yêu cầu pha chế, thời gian và mã đơn. **Theo bàn** đổi cách xem theo từng bàn.
3. Pha chế đọc yêu cầu và làm món. Khi thực tế đã giao món cho khách, nhân viên phục vụ bấm **Đã giao N** tại dòng món trên màn Order, hoặc **Đã giao tất cả** nếu đã giao hết các dòng đang hiển thị. KDS tự cập nhật và bỏ các dòng đã giao; không cần thao tác thêm tại quầy pha chế.
4. Món gọi thêm tự cộng vào tổng nhưng vẫn có dòng, thời gian và mã đơn riêng. Xác nhận giao một dòng không làm mất món mới của bàn khác.
5. Không tự đánh dấu đã xong/giao theo bộ đếm thời gian. Nếu phục vụ chưa xác nhận đã giao, món vẫn hiện để không bỏ sót.
6. Khi **Thanh toán & trả bàn**, món chưa xác nhận đã giao tự chuyển sang **Đã hủy**, rời KDS và được trừ khỏi hóa đơn. Nếu dòng 5 món đã giao 3 thì chỉ hủy/trừ tiền 2 món còn lại. Màn Order hiện trước số món hủy và tiền cần thu. Hãy xác nhận đúng các món đã ra bàn trước khi trả bàn. **Gửi & thanh toán** trả trước vẫn giữ món để pha.

Tìm bằng tên món, tên bàn hoặc mã đơn. KDS mở ngay danh sách đã nhận, không có các tab chờ/đang pha cần chuyển qua lại. Chi tiết bàn mở sẵn; có thể nhấn **Chi tiết phân bổ** để thu gọn. Lịch sử được xem riêng qua nút **Lịch sử**.

### ❌ 3. Hủy Món Trên KDS (Hết Hàng)

Khi hết nguyên liệu / không làm được món:

1. Tại đúng dòng món của bàn, nhấn **Hủy món**. Mỗi dòng chỉ có một nút hủy; không có nút hủy cả nhóm ở đầu thẻ. Chỉ áp dụng cho hóa đơn đang mở.
   Sau khi xác nhận, hộp thoại đóng và dòng đang hủy tạm khóa. Bạn vẫn có thể thao tác trên các dòng món khác.
2. Kiểm tra danh sách bàn, mã đơn và số lượng trong cửa sổ xác nhận. Nếu món đã được nhận pha/đã xong, cần trao đổi với phục vụ trước khi xác nhận hủy.
3. Món rời hàng chờ, được tra cứu tại **Lịch sử → Đã hủy**, **tiền bị trừ khỏi hóa đơn**. Hủy theo cả dòng món, không ảnh hưởng các bàn khác nếu chỉ chọn dòng của một bàn.
4. Phục vụ / thu ngân thông báo khách và **order món khác** trên màn Order (đơn vẫn mở).

> ⚠️ Hủy món trên KDS **không** đóng bàn. Chỉ hủy cả đơn từ màn Order (mục 6.4).

Món mới đã được nhận tự động, nên cần đổi số lượng/công thức sau khi gửi thì báo pha chế rồi hủy/gọi lại theo quy trình trên. Nút **Sửa số lượng** chỉ còn áp dụng cho dữ liệu cũ chưa được nhận.

### 📱 4. Thao Tác Trên Điện Thoại & Tablet

- **Điện thoại dọc**: thẻ món xếp một cột, ô tìm kiếm đủ chiều ngang; mỗi thẻ có khoảng cách, viền, bóng và nền rõ ràng. Nút hủy cao ít nhất 44px, nằm đúng dòng bàn.
- **Tablet dọc/ngang**: số cột tự điều chỉnh theo vùng nội dung còn lại sau thanh điều hướng; nội dung dài tự xuống dòng. Có thể xoay màn hình trong khi xem hoặc nhập số lượng.
- **Tùy chọn**: nhấn để mở/đóng cấu hình thời gian cảnh báo. Nút **Lịch sử** (biểu tượng đồng hồ trên màn hình hẹp) mở trang tra cứu riêng.
- **Xác nhận hủy**: trên điện thoại, bảng mở từ dưới; màn hình rộng mở ở giữa. Nút xác nhận giữ ở cuối bảng và nội dung dài cuộn riêng.
- **Điện thoại ngang/màn hình thấp**: cuộn cả vùng pha chế để tới danh sách và nút thao tác. Nút **Toàn màn hình** dùng khi trình duyệt hỗ trợ.
- Khi mất mạng, thao tác bị khóa. Kết nối lại sẽ tự lấy dữ liệu mới. Nếu món đã đổi trên thiết bị khác, kiểm tra lại số lượng rồi thao tác; hệ thống không tự gửi lại lệnh cũ.

### 🕒 5. Lịch Sử Pha Chế

1. Nhấn **Lịch sử** trên KDS để mở `/kds/history`. Mặc định tra cứu hôm nay, theo thời điểm cập nhật gần nhất (giờ Việt Nam).
2. Chọn **Từ ngày / Đến ngày**, trạng thái **Đã xong / Đã phục vụ / Đã hủy** hoặc tất cả lịch sử; nhập tên món, tên bàn hoặc `#mã đơn` nếu cần. Nhấn **Lọc lịch sử**.
3. Chọn số dòng mỗi trang (20/50/100), dùng **Trang trước / Trang sau**. **Hôm nay** đặt lại bộ lọc về ngày hiện tại.
4. Đây là màn tra cứu, không có nút nhận, hoàn thành hay hủy. Dòng món đang pha dở vẫn nằm ở hàng đợi; trạng thái phục vụ cập nhật từ màn Order.
5. Nhấn **Quay lại pha chế** để nhận đơn mới. Lịch sử pha chế khác với **Lịch sử đơn** (`/history`) dành cho quản lý/thu ngân tra cứu hóa đơn.

---

## 5. QUY TRÌNH 3: QUẢN LÝ BÀN BI-A & TÍNH TIỀN GIỜ

Áp dụng bàn loại **Bi-a** (`BILLIARD`). Có thể thao tác từ **Sơ đồ bàn → Order**, hoặc trang **Giờ Bi-a** (`/billiard`).

### 🎱 1. Trang Giờ Bi-a (`/billiard`)

1. Xem tất cả bàn bi-a, đồng hồ realtime, tiền tạm tính.
2. **`Bắt đầu`**: mở phiên chơi.
   Trong lúc gửi lệnh và đồng bộ dữ liệu, chỉ nút của bàn đang thao tác bị khóa. Các bàn khác vẫn bắt đầu/kết thúc độc lập; không bấm lặp để tạo nhiều phiên trên cùng một bàn. Nếu có lỗi, bàn được mở khóa để thử lại sau khi đồng bộ.
3. **`Gọi nước`**: sang màn Order của bàn đó để order đồ uống.
4. **`Kết thúc`**: chốt giờ, xác nhận tiền phiên chơi.
   Sau khi chốt, đồng hồ dừng. Nút **Bắt đầu phiên mới** cần xác nhận riêng nếu khách tiếp tục chơi, tránh chạm lặp làm mở phiên ngoài ý muốn.

### 🔗 2. Liên Kết Với Hóa Đơn

- Khi **bắt đầu** giờ bi-a, hệ thống gắn phiên chơi vào **đơn OPEN** của bàn (tự tạo đơn nếu chưa có).
- Khi **kết thúc**, tiền giờ được **cộng vào tổng đơn**.
- Khi **thanh toán & trả bàn**, phiên đang chơi (nếu còn) sẽ được xử lý / dừng theo luồng checkout.
- Khi **hủy cả đơn**, phiên bi-a đang chơi (nếu có) **kết thúc và không tính tiền**.

### ⏱️ 3. Từ Màn Order Của Bàn Bi-a

1. Mở bàn bi-a trên sơ đồ → Order.
2. Mục **Giờ chơi Bi-a** trong khu vực giỏ / hóa đơn:
   - **`Bắt đầu tính giờ`**
   - **`Kết thúc (Chốt tiền)`**
3. Nhiều lượt chơi trong ngày được lưu theo từng phiên trên đơn.

---

## 6. QUY TRÌNH 4: THANH TOÁN, TRẢ BÀN, HỦY MÓN & HỦY ĐƠN

### 💵 1. Thanh Toán Đơn Trả Sau

1. Mở bàn (hoặc **Mang về**) còn đơn chưa đóng.
2. Chọn phương thức:
   - **Tiền mặt**
   - **Chuyển khoản**: hiển thị mã VietQR / thông tin chuyển khoản theo số tiền đơn.
3. Nhấn **`Thanh toán & trả bàn`** (hoặc nút tương đương trên màn Order).
4. Đơn chuyển trạng thái hoàn thành; bàn về **Trống** (thẻ mang về về trạng thái sẵn sàng đơn mới).
5. Có thể **Xuất hóa đơn** (in) trước / sau khi chốt tùy thao tác trên màn hình.

### 🧹 2. Trả Bàn Cho Đơn Đã Thanh Toán Trước

- Khách đã trả trước, khi ra về: mở bàn → **`Trả bàn`**.
- Bàn về **Trống** trên sơ đồ.

### ✅ 3. Ra Món (Phục Vụ)

Trên màn Order, khối **Món đã gửi bếp**:

- Badge trạng thái: Đã nhận / Đã xong (dữ liệu cũ) / Đã phục vụ…
- **`Đã giao N`**: xác nhận đã bưng đủ số món của dòng đó ra bàn. **Đã giao tất cả** áp dụng cho các dòng chưa giao đang hiển thị. Không cần chờ pha chế bấm xong trên KDS.
- Khi một dòng đang được cập nhật, bạn vẫn có thể xử lý các dòng khác. Nút **Thanh toán & trả bàn** mở lại sau khi đơn đã đồng bộ.
- **`Ra tất cả`**: xác nhận bưng hết các món chưa ra.

### ❌ 4. Hủy 1 Món (Hết Hàng / Khách Đổi Món)

**Khi nào dùng:** quán hết nguyên liệu món đã gửi bếp, hoặc khách muốn đổi sang món khác.

1. Mở bàn → Order → khối **Món đã gửi bếp**.
2. Nhấn icon **`✕`** cạnh món cần hủy → xác nhận **Hủy món**.
3. Kết quả:
   - Món chuyển **Đã hủy** (gạch ngang, vẫn thấy trong danh sách đã hủy).
   - Tiền món **không còn** trong tổng hóa đơn.
   - Món **biến mất** khỏi hàng chờ KDS.
   - Đơn **vẫn mở**, bàn vẫn đang phục vụ.
4. Thêm món khác vào giỏ → **Gửi order** như bình thường.

> Có thể hủy món từ **KDS** (mục 4.3) nếu pha chế phát hiện hết hàng trước.

### 🚫 5. Hủy Cả Đơn (Khách Về / Không Dùng Nữa)

**Khi nào dùng:** khách order xong rồi muốn về, không thanh toán / không dùng bàn nữa.

1. Mở bàn còn đơn OPEN → Order.
2. Trên header **Giỏ hàng**, bấm icon **`⋯` (Tùy chọn)** → **Hủy cả đơn**.
3. Đọc kỹ popup xác nhận → **Xác nhận hủy đơn**.
4. Kết quả:
   - Toàn bộ món chưa thanh toán bị hủy.
   - Phiên bi-a đang chơi (nếu có) kết thúc, **không tính tiền**.
   - Đơn lưu lịch sử với trạng thái **Đã hủy**.
   - Bàn về **Trống** trên sơ đồ.
   - Hệ thống đưa về Sơ đồ bàn.

> ⚠️ Không nhầm **Hủy món** (chỉ 1 món, bàn vẫn phục vụ) với **Hủy cả đơn** (đóng bàn).

### ✅ 6. Điều Kiện Checkout

- Các món còn hiệu lực (chưa hủy) được tính vào tổng tiền.
- Phiên bi-a đang mở sẽ được xử lý kèm khi đóng đơn thanh toán.

---

## 7. QUY TRÌNH 5: TRA CỨU LỊCH SỬ ĐƠN HÀNG

Dành cho **ADMIN** và **CASHIER** tại **Lịch sử đơn** (`/history`).

### 🔍 1. Bộ Lọc

- **Preset ngày**: Hôm nay / 7 ngày / 30 ngày / khoảng tùy chọn (Từ — Đến).
- **Bàn**, **Loại bàn** (Nước / Bi-a), **Nhân viên**.
- **Trạng thái đơn** (gồm **Đã hủy**), **Phương thức thanh toán**.
- **Đơn gọi thêm**: chỉ đơn gắn với đơn trước / không phải gọi thêm.
- **Khoảng tiền** (tối thiểu — tối đa).
- **Từ khóa**: mã đơn, tên bàn, nhân viên…
- **Sắp xếp** theo thời gian đóng / số tiền (tăng hoặc giảm).

### 📄 2. Phân Trang

- Chọn **Mỗi trang**: 10 / 20 / 50.
- Điều hướng trang bằng nút số trang / mũi tên.

### 🧾 3. Bảng Kết Quả & Chi Tiết

Trên danh sách xem nhanh:

- Mã đơn (`#…`), badge **gọi thêm** (nếu có đơn trước).
- Bàn / chủ bàn, tóm tắt món, khung giờ bi-a (nếu có).
- Thời gian đóng, nhân viên, PTTT, tổng tiền, trạng thái (Hoàn thành / Đã hủy…).

Nhấn **`Xem`** → **Chi tiết đơn** (`/history/:id`):

- Đầy đủ món (món đã hủy được đánh dấu riêng), phiên bi-a, thanh toán.
- Nếu là đơn gọi thêm: liên kết **xem đơn trước đó**.

---

## 8. QUY TRÌNH 6: BÁO CÁO DOANH THU & BIỂU ĐỒ THỐNG KÊ

Dành cho **ADMIN** tại **Báo cáo doanh thu** (`/dashboard/reports`).

### 📅 1. Chọn Khoảng Thời Gian

- Preset: **Hôm nay** / **7 ngày qua** / **30 ngày qua** / **Tháng này**.
- Hoặc chọn ngày **Từ — Đến** tùy chỉnh.
- Nút làm mới để tải lại dữ liệu.

### 📊 2. Thẻ KPI Tóm Tắt

| Thẻ | Ý nghĩa |
| :--- | :--- |
| **Tổng doanh thu** | Doanh thu đơn đã thanh toán trong kỳ |
| **Doanh thu đồ uống** | Tiền nước / món + % tỷ trọng |
| **Doanh thu giờ bi-a** | Tiền giờ chơi + % tỷ trọng |
| **Đơn hàng & AOV** | Số đơn hoàn thành và giá trị trung bình / đơn |

### 📈 3. Các Biểu Đồ

1. **Xu hướng doanh thu theo ngày** — đường diện tích; badge đỉnh ngày / trung bình / số ngày có đơn.
2. **Cơ cấu Đồ uống vs Giờ bi-a** — thanh tỷ trọng + donut + số tiền từng phần.
3. **Phương thức thanh toán** — donut + danh sách % (Tiền mặt, QR, chuyển khoản…).
4. **Top 10 món bán chạy** — podium Top 3 + thanh xếp hạng theo số lượng.
5. **Doanh thu theo nhân viên** — thanh đóng góp từng nhân viên (tag Top 1).

> 💡 Báo cáo chỉ tính đơn **đã hoàn thành / đã thanh toán**. Đơn **đã hủy** không vào doanh thu.

---

## 9. QUY TRÌNH 7: QUẢN LÝ MENU, GIÁ BI-A, BÀN & NHÂN VIÊN

Dành cho **ADMIN**.

### 🍹 1. Món & Giá Bán (`/menu`)

- CRUD danh mục, món, topping; hình ảnh; bật/tắt tùy chọn đá–đường.
- Sắp xếp / ẩn món không bán.

### 🎱 2. Giá Bàn Bi-a (`/pricing`)

- Cấu hình đơn giá theo khung giờ / ngày / từng bàn (nếu có).

### 👥 3. Quản Lý Nhân Viên (`/staff`)

- **Thẻ thống kê**: Tổng nhân viên / Đang hoạt động / Đã khóa.
- **Tìm kiếm** (tên, tài khoản, SĐT — có debounce).
- **Lọc** theo vai trò và trạng thái (hoạt động / đã khóa).
- **Phân trang**: 10 / 20 / 50 dòng mỗi trang.
- **Thao tác**:
  - Thêm / sửa nhân viên (họ tên, SĐT, vai trò, trạng thái).
  - Đặt lại mật khẩu.
  - Khóa / mở khóa (không khóa được chính tài khoản đang đăng nhập; không khóa admin cuối cùng đang hoạt động).

### 🪑 4. Quản Lý Bàn (`/tables`)

- Thêm / sửa bàn nước hoặc bi-a (tên, loại, khu vực, sức chứa, bật/tắt hiển thị).
- **Ẩn bàn** khỏi sơ đồ (không xóa lịch sử); **không ẩn** được bàn đang phục vụ.
- Tạo bàn tên **`Mang về`** (loại bàn nước) để hiện thẻ order mang về trên sơ đồ.
- Chỉ bàn **đang hoạt động** mới hiện trên Sơ đồ bàn khi order.

---

## 10. ĐĂNG NHẬP & PHIÊN LÀM VIỆC

1. Truy cập `/login`, nhập tài khoản / mật khẩu.
2. **Token đăng nhập có hiệu lực 1 ngày** (24 giờ).
3. Khi **hết hạn**, **không có token**, hoặc token **không hợp lệ**:
   - Hệ thống xóa phiên làm việc.
   - Tự chuyển về trang **Đăng nhập**.
4. Nếu không đủ quyền vào một trang → màn **403**.
5. **Đăng xuất** bằng nút ở sidebar / menu tài khoản.

---

## 💡 LƯU Ý KHI VẬN HÀNH

1. **Trình duyệt**: ưu tiên **Chrome** hoặc **Edge** để TTS tiếng Việt ổn định.
2. **Âm thanh KDS**: lần đầu cần tương tác (click / bật âm thanh) để trình duyệt cho phép phát loa.
3. **Order mang về** dùng chung quầy `Mang về` nhưng mỗi khách có một đơn riêng. Quầy vẫn hiện **Đang có đơn** cho tới khi các đơn đang mở đã được thanh toán hoặc hủy.
4. **Bi-a + nước**: nên gắn cùng một bàn để tiền giờ và đồ uống gom một hóa đơn.
5. **Hủy món ≠ Hủy đơn**:
   - Icon **`✕`** = hủy **1 món** (hết hàng / đổi món) → bàn vẫn phục vụ, order món khác được.
   - Menu **`⋯` → Hủy cả đơn** = khách về / bỏ đơn → bàn trống, đơn lưu **Đã hủy**.
6. **Hard refresh (Ctrl+F5)** nếu giao diện / âm thanh không cập nhật sau khi triển khai phiên bản mới.

# Gọi món bằng QR

Dữ liệu mẫu có 12 bàn nước, từ **Bàn 1** đến **Bàn 12**. Migration [V16](backend/src/main/resources/db/migration/V16__add_drink_tables_8_to_12.sql) bổ sung tên bàn còn thiếu trong nhóm **Bàn 8–12** vào **Sân ngoài**, mỗi bàn 4 chỗ và có QR riêng. Link gọi món dùng ID của bàn. Mở **Quản lý bàn** để lấy đúng link QR.

1. Quản trị vào **Quản lý bàn**, chọn **Mã QR** để xem, in, sao chép đường dẫn, tắt hoặc tạo lại mã của từng bàn.
2. Khách quét QR để xem menu. Nhân viên cũng có thể mở phiên từ **Đơn khách tự gọi**. Khi bàn chưa có khách đang được phục vụ, việc mở phiên hoặc xem menu vẫn giữ bàn **Trống** trên sơ đồ.
3. Sau khi khách **gửi yêu cầu gọi món thành công**, bàn chuyển sang **Đang phục vụ**. Khách có thể sửa tùy chọn, ghi chú và số lượng trong giỏ trước khi gửi. Món chờ duyệt chỉ được cộng vào hóa đơn và chuyển xuống pha chế sau khi xác nhận.
   Các topping đã chọn hiển thị dưới tên món trong giỏ hàng và trong hộp xác nhận gửi món. Tạm tính đã bao gồm phụ thu topping.
   Trong **Món đã gọi**, khách theo dõi trạng thái bằng nhãn màu. Màu vàng là chờ xác nhận, xanh lá là đã xác nhận, xanh dương là xác nhận một phần và đỏ là từ chối hoặc hủy.
   Món đã xác nhận hiển thị trong một thẻ cùng với giá và tiến độ pha chế hoặc phục vụ. Món chưa được nhận vẫn hiển thị riêng cùng lý do nếu có.
   Thời gian chờ của yêu cầu món và yêu cầu hỗ trợ được tính từ thời điểm hệ thống ghi nhận.
4. Nhân viên vào **Đơn khách tự gọi** để xác nhận toàn bộ, bỏ chọn các dòng không phục vụ để xác nhận một phần, hoặc từ chối và nhập lý do. Bàn có yêu cầu QR chờ duyệt được đánh dấu vàng trên **Sơ đồ bàn**; chạm vào bàn sẽ mở danh sách duyệt. Sau khi xác nhận, món được thêm vào đơn hiện tại của bàn và chuyển KDS theo nghiệp vụ sẵn có.
5. Khách xem giá, tổng hóa đơn, trạng thái từng món và số lượng đã pha/đã phục vụ trong mục **Đã gọi**. Mục **Hỗ trợ** cho phép gọi nhân viên, xin hủy món, gửi yêu cầu khác hoặc yêu cầu thanh toán. Nhân viên bấm **Tiếp nhận**, sau đó **Đã xử lý**; khách thấy trạng thái mới trên điện thoại.
6. Khi khách rời bàn, nhân viên dùng **Đóng phiên QR** nếu khách chỉ xem menu. Với bàn đã có đơn, dùng **Mở đơn / trả bàn** để kết thúc lượt khách và đóng phiên QR.
7. Quản trị cấu hình chế độ duyệt, âm báo, quyền gọi thêm/xem tổng/gọi nhân viên/yêu cầu thanh toán, giới hạn món và giá trị, giãn cách gửi yêu cầu, thời hạn token ở đầu trang **Đơn khách tự gọi**. Mặc định duyệt thủ công. Quản trị có thể đánh dấu món **Tạm hết món** trong **Món & giá bán**.

   Số cạnh **Đơn khách tự gọi** là số bàn có yêu cầu chờ duyệt. Khi bật **Âm báo đơn mới**, dashboard đọc “Bàn … có đơn mới” lúc bàn gửi yêu cầu đầu tiên. Các yêu cầu tiếp theo được gom vào cùng thông báo cho đến khi nhân viên xử lý hết yêu cầu chờ của bàn. Với đơn tự xác nhận, lời báo phát khi khách gửi thành công. Khi nhận món QR, KDS đọc tên bàn và món cần pha. Nếu trình duyệt yêu cầu tương tác để phát âm thanh, hãy chạm hoặc bấm một lần trên dashboard.
8. Mở **Hỗ trợ QR** trên thanh điều hướng để tiếp nhận hoặc xử lý yêu cầu hỗ trợ. Chuyển sang **Lịch sử yêu cầu QR** để lọc theo bàn, ngày và trạng thái. Số trên thanh điều hướng cho biết yêu cầu món đang chờ duyệt và yêu cầu hỗ trợ đang chờ tiếp nhận.
9. Chọn **Bật thông báo máy** trong **Hỗ trợ QR** và cấp quyền cho trình duyệt. Khi POS vẫn mở trên trình duyệt máy tính, yêu cầu mới có thể hiện trong khu vực thông báo của hệ điều hành lúc bạn đang ở tab hoặc ứng dụng khác. Nhấn thông báo để mở đúng màn hình xử lý.
10. **Báo cáo doanh thu** hiển thị tỷ lệ đơn dùng QR, thời gian duyệt/pha chế và doanh thu theo nguồn. Báo cáo doanh thu chỉ tính hóa đơn đã thanh toán.

Trước khi in QR, bắt buộc đặt `VITE_PUBLIC_ORDER_URL` thành địa chỉ HTTPS công khai của frontend. Cấu hình `VITE_API_URL`, `VITE_WS_URL` và các biến backend theo [.env.example](.env.example). Frontend và backend phải truy cập được từ điện thoại khách qua Wi-Fi và mạng di động. Migration [V17](backend/src/main/resources/db/migration/V17__reset_tables_with_only_an_idle_qr_visit.sql) đưa các bàn bị đánh dấu do lượt quét QR cũ về **Trống** khi đơn chưa phát sinh món, yêu cầu gọi món hoặc thanh toán.

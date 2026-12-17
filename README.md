# Mazda HUD Diagnostic V0.1 (Chế độ Chỉ Đọc) + Cloud CI/CD

Dự án Android hoàn chỉnh cho màn hình Android FYT (Mazda CX-5 / CANBUS BNR MAZDA), hỗ trợ biên dịch APK và giải mã APK hoàn toàn trên đám mây bằng **GitHub Actions** (không cần máy tính, không cần cài Android Studio).

## 1. An toàn tuyệt đối
- **Chỉ đọc (Read-only):** Không gửi bất kỳ lệnh điều khiển nào tới xe, không gọi `RemoteModuleProxy.cmd()`, không ghi vào phân vùng hệ thống, không ảnh hưởng camera 360 (`com.syu.fourcamera2` / `aw3603D`) hay MCU.
- Có thể cài đặt trực tiếp qua USB và gỡ bỏ như ứng dụng Android thông thường.

## 2. Cách biên dịch thành file `.apk` bằng điện thoại (không cần PC)
1. Tạo một tài khoản miễn phí trên [GitHub](https://github.com) và tạo một kho lưu trữ **Private** mới (ví dụ: `mazda-hud-diag`).
2. Giải nén file `MazdaHUD-Diagnostic-v0.1-Project.zip` và tải toàn bộ thư mục/tệp bên trong lên kho lưu trữ (giữ nguyên cấu trúc `.github/workflows/...`).
3. Vào tab **Actions** trên GitHub -> chọn workflow **Build Mazda HUD Diagnostic V0.1 APK** -> bấm **Run workflow**.
4. Chờ khoảng 2-3 phút cho đến khi dấu tích xanh xuất hiện.
5. Kéo xuống mục **Artifacts** -> tải về gói `MazdaHUD-Diagnostic-v0.1-APK` (bên trong có `MazdaHUD-Diagnostic-v0.1.apk` và `SHA256SUMS.txt`).

## 3. Cách giải mã tự động APK gốc trên đám mây (để xác minh bytecode Giai đoạn B & C)
1. Vào tab **Actions** -> chọn workflow **Cloud Reverse Engineering FYT APKs (Verify-First)** -> bấm **Run workflow**.
2. Dán File ID của `190000000_com.syu.canbus.apk` và `190000000_com.syu.ms.apk` (đảm bảo quyền xem "Bất kỳ ai có đường liên kết").
3. Sau khi chạy xong, tải artifact `FYT-Reverse-Engineering-Report` (`fyt-re-report.zip`) và tải file đó lên cuộc trò chuyện để kiểm chứng 100% bytecode trước khi xây dựng `Mazda HUD Test V0.1`.

## 4. Cài đặt lên màn hình Android FYT bằng USB
1. Copy `MazdaHUD-Diagnostic-v0.1.apk` vào USB (định dạng FAT32).
2. Cắm USB vào cổng USB của màn hình Android trên xe.
3. Mở **Quản lý tệp (File Manager)** trên màn hình -> chọn USB -> chạm vào `MazdaHUD-Diagnostic-v0.1.apk` -> chọn **Cài đặt** (cho phép cài từ nguồn không xác định nếu được hỏi).
4. Mở ứng dụng **Mazda HUD Diagnostic V0.1** -> bấm **Chạy chẩn đoán (Chỉ đọc)** -> bấm **Lưu TXT + JSON**.
5. Copy file `.txt` và `.json` từ thư mục hiển thị trên màn hình (hoặc dùng nút **Chia sẻ / Copy USB**) sang USB.

## 5. Gỡ bỏ ứng dụng
Vào **Cài đặt (Settings) -> Ứng dụng (Apps) -> Mazda HUD Diagnostic V0.1 -> Gỡ cài đặt (Uninstall)**.

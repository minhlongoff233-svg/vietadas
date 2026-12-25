# VietADAS 0.2 - Hướng dẫn

## 1. Tạo APK (làm trên Chrome, miễn phí)
1. Đăng ký github.com, vào https://github.com/new, đặt tên `vietadas`, tích **Add a README**, bấm **Create repository**.
2. **Add file > Upload files**: chọn `VietADAS.zip` (không giải nén), bấm **Commit changes**.
3. **Add file > Create new file**: tên `.github/workflows/build.yml`, dán nội dung file `build.yml`, bấm **Commit changes**.
4. Tab **Actions**: chờ lần chạy mới nhất có dấu xanh.
5. Bấm vào lần chạy đó, mục **Artifacts**, tải **VietADAS-apk**, giải nén, cài `app-debug.apk` (cho phép cài từ nguồn không xác định).

Dấu đỏ: bấm vào bước bị lỗi, chụp màn hình dòng có chữ `error` hoặc `e:`.
Bản build sau có thể phải gỡ bản cũ rồi mới cài được.

## 2. Sử dụng
1. Nối Wi-Fi camera `CDR_...`, chọn giữ kết nối dù không có Internet.
2. Tắt VPN, Fake GPS, đóng app Viidure.
3. Mở VietADAS, cho phép **vị trí chính xác** và thông báo, bấm **BẬT CẢNH BÁO**.
4. Cài đặt pin của app: **Không hạn chế**. Cài giọng đọc tiếng Việt (Google TTS).

## 3. Chức năng
- Đọc biển báo, đèn: 82 lớp, gồm tốc độ 10-120, các biển cấm, nguy hiểm, đèn đỏ/xanh.
- Cập nhật mức cảnh báo quá tốc độ theo biển đọc được.
- Cảnh báo va chạm trước, quá gần, người đi bộ, xe trước đã đi.

## 4. Giới hạn
- Chưa phải ADAS chuyên dụng. Chưa có cảnh báo lệch làn.
- Không nhận được mọi loại biển; biển xa, mờ, ban đêm, mưa dễ sót hoặc nhầm.
- Đèn đỏ/xanh có thể là đèn của hướng khác.
- Mức tốc độ đọc được không xét loại xe, làn đường. Luôn tuân theo biển thực tế.
- Máy nóng: hạ độ sáng, đừng để ngoài nắng.

## 5. Nguồn mở dùng trong app
- Mô hình biển báo (Apache-2.0 theo tác giả, huấn luyện bằng Ultralytics YOLO11): https://huggingface.co/star092304/traffic-sign-detection-vietnam-yolo
- Phát hiện xe, người: MediaPipe EfficientDet-Lite0
- ONNX Runtime, AndroidX Media3

# VietADAS 0.3

Cảnh báo lái xe từ camera hành trình qua Wi-Fi: đọc biển báo, quá tốc độ, va chạm, người đi bộ, xe phía trước đã đi.

## Cài đặt
- GitHub tự dựng APK mỗi lần đẩy mã. Tải bản mới nhất ở mục Releases (tệp `VietADAS.apk`).
- Từ bản 0.3 ký bằng khoá cố định do GitHub giữ nên cài đè được các bản sau. Bản 0.2 ký bằng khoá khác, phải gỡ trước một lần.

## Sử dụng
1. Mở VietADAS, cho phép vị trí chính xác, thông báo và thiết bị Wi-Fi ở gần.
2. Bấm **QUÉT MÃ QR TRÊN MÀN HÌNH CAMERA** (hoặc nhập tên Wi-Fi `CDR_...` và mật khẩu bằng tay).
3. Bấm **BẬT CẢNH BÁO**. Điện thoại hỏi nối Wi-Fi camera thì bấm Kết nối.
4. Tắt VPN, Fake GPS, đóng app Viidure. Cài đặt pin của app: Không hạn chế. Cài giọng đọc tiếng Việt (Google TTS).
5. Lỗi video: xem **Nhật ký kết nối** ở cuối màn hình, bấm Sao chép nhật ký để gửi người hỗ trợ.

## Nút tính năng
Đọc biển báo, cảnh báo quá tốc độ, va chạm/giữ khoảng cách, người đi bộ, xe phía trước đã đi, đèn giao thông/biển dừng, giọng nói, tự dò đường dẫn video.

## Giới hạn
- Chưa phải ADAS chuyên dụng, chưa có cảnh báo lệch làn. Biển xa, mờ, ban đêm, mưa dễ sót hoặc nhầm.
- Mức tốc độ đọc được không xét loại xe, làn đường. Luôn tuân theo biển thực tế.
- Máy nóng: hạ độ sáng, đừng để ngoài nắng.

## Nguồn mở dùng trong app
- Mô hình biển báo (Apache-2.0, YOLO11): https://huggingface.co/star092304/traffic-sign-detection-vietnam-yolo
- Phát hiện xe, người: MediaPipe EfficientDet-Lite0
- ONNX Runtime, AndroidX Media3, Google code scanner

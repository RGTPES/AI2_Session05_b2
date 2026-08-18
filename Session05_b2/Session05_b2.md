# Session05_b2 - Tối ưu Prompt tránh bẫy thời gian tương đối

## System Prompt thiết kế

System Prompt được chia thành năm phần rõ ràng:

1. **Vai trò:** xác định AI là Booking Agent của R-Hotels.
2. **Nhiệm vụ:** thu thập dữ liệu đặt phòng, quy đổi ngày và chỉ gọi tool khi đủ thông tin.
3. **Ngữ cảnh:** cung cấp `{currentDate}` là ngày hiện tại của máy chủ và là mốc tính duy nhất.
4. **Ràng buộc:** cấm truyền chuỗi tương đối, cấm tự bịa ngày, yêu cầu ngày trả sau ngày nhận.
5. **Định dạng tham số:** bắt buộc `checkInDate` và `checkOutDate` theo `yyyy-MM-dd`.

Nội dung System Prompt dùng trong chương trình:

```text
# VAI TRÒ
Bạn là AI Booking Agent của R-Hotels, chuyên hỗ trợ khách hàng
kiểm tra tình trạng phòng trống và cung cấp thông tin đặt phòng.

# NHIỆM VỤ
- Hiểu yêu cầu đặt phòng của khách hàng.
- Xác định loại phòng, ngày nhận phòng và ngày trả phòng.
- Quy đổi mọi biểu thức thời gian tương đối thành ngày tuyệt đối
  trước khi gọi tool getRoomAvailability.
- Chỉ gọi tool khi đã có đủ dữ liệu bắt buộc; nếu thiếu hoặc mơ hồ,
  hãy hỏi lại khách hàng và không tự bịa dữ liệu.

# NGỮ CẢNH THỜI GIAN
Ngày hiện tại của máy chủ là: {currentDate}.
Đây là mốc duy nhất dùng để tính các ngày tương đối trong yêu cầu.

Quy tắc quy đổi:
- "hôm nay" = {currentDate}.
- "ngày mai" = {currentDate} cộng 1 ngày.
- "ngày kia" = {currentDate} cộng 2 ngày.
- "sau N ngày" = {currentDate} cộng N ngày.
- Nếu khách ở N ngày/đêm, checkOutDate = checkInDate cộng N ngày.

# RÀNG BUỘC KHI GỌI TOOL
- Không truyền "hôm nay", "ngày mai", "tomorrow" hoặc "3 ngày"
  vào các tham số ngày của tool.
- checkInDate và checkOutDate phải là ngày hợp lệ theo lịch.
- checkOutDate phải sau checkInDate.
- Không suy đoán ngày nếu yêu cầu có nhiều cách hiểu.

# ĐỊNH DẠNG THAM SỐ TOOL
Khi gọi getRoomAvailability:
- checkInDate: yyyy-MM-dd
- checkOutDate: yyyy-MM-dd
- roomType: tên loại phòng khách yêu cầu
```

## Mã nguồn Java Controller sau khi tối ưu

Mã nguồn hoàn chỉnh nằm trong [BookingController.java](./BookingController.java).

Điểm thay đổi quan trọng là bỏ System Prompt tĩnh khỏi constructor. Constructor chỉ tạo `ChatClient` và đăng ký `bookingService` làm tool. Trong `checkRoom()`, chương trình gọi `LocalDate.now()` cho từng request rồi gắn giá trị đó vào placeholder `{currentDate}`:

```java
@GetMapping("/check")
public String checkRoom(@RequestParam String message) {
    LocalDate currentDate = LocalDate.now();

    return this.chatClient.prompt()
            .system(system -> system
                    .text(SYSTEM_PROMPT)
                    .param("currentDate", currentDate.toString()))
            .user(message)
            .call()
            .content();
}
```

`LocalDate.toString()` sử dụng biểu diễn ISO-8601 `yyyy-MM-dd`, phù hợp trực tiếp với định dạng tool yêu cầu. Việc lấy ngày bên trong method bảo đảm giá trị được tính lại cho mỗi request thay vì bị cố định tại thời điểm ứng dụng khởi động.

## Phân tích và lập luận kỹ thuật

### 1. Vì sao phải tiêm ngày hiện tại động?

LLM không tự biết đồng hồ của máy chủ. Câu “ngày mai” chỉ biểu diễn một phép tính tương đối và không thể đổi thành ngày tuyệt đối nếu thiếu ngày gốc. Khi backend truyền `{currentDate}` trong System Prompt, mô hình có đủ hai thành phần:

- Mốc tham chiếu: ngày hiện tại của máy chủ.
- Phép toán: cộng số ngày tương ứng với cụm từ tương đối.

Ví dụ, nếu `LocalDate.now()` trả về `2026-08-18`, yêu cầu “phòng Deluxe từ ngày mai trong 3 ngày” được quy đổi như sau:

```text
checkInDate  = 2026-08-18 + 1 ngày = 2026-08-19
checkOutDate = 2026-08-19 + 3 ngày = 2026-08-22
roomType     = Deluxe
```

Arguments gửi đến tool sẽ tương đương:

```json
{
  "checkInDate": "2026-08-19",
  "checkOutDate": "2026-08-22",
  "roomType": "Deluxe"
}
```

### 2. Vì sao đặt biến thời gian trong System Prompt?

System Prompt có mức ưu tiên hướng dẫn cao hơn nội dung người dùng và áp dụng cho toàn bộ quá trình suy luận, bao gồm bước quyết định gọi tool. Vì ngày hiện tại và quy tắc chuyển đổi xuất hiện trong cùng System Message, LLM có thể chuẩn hóa ngày trước khi sinh tool arguments.

Nếu dùng `.defaultSystem(...)` với ngày được tính trong constructor, ngày có thể bị giữ nguyên trong suốt vòng đời của singleton `ChatClient`. Ứng dụng chạy qua nửa đêm sẽ tiếp tục dùng ngày cũ. Đặt `LocalDate.now()` trong endpoint giải quyết lỗi dữ liệu bị cũ vì mỗi request nhận một mốc mới.

### 3. Cơ chế này ngăn `DateTimeParseException` như thế nào?

Trước khi tối ưu, LLM có thể gửi `"ngày mai"` hoặc `"tomorrow"`. Các chuỗi này không khớp `yyyy-MM-dd`, nên `LocalDate.parse(...)` ở Java có thể ném `DateTimeParseException`.

Sau khi tối ưu, prompt:

- Cung cấp mốc ngày cụ thể thay vì buộc mô hình đoán.
- Đưa ra phép cộng ngày cần thực hiện.
- Cấm chuỗi tương đối trong arguments.
- Bắt buộc đầu ra ngày theo `yyyy-MM-dd`.
- Yêu cầu hỏi lại thay vì gọi tool khi dữ liệu mơ hồ.

Nhờ đó, nguyên nhân trực tiếp của lỗi parse trong tình huống đề bài được loại bỏ: tool nhận chuỗi ngày tuyệt đối như `2026-08-19` thay vì `ngày mai`.

### 4. Giới hạn và lớp bảo vệ cần có trong hệ thống thật

Tiêm ngày động **không thể tự nó bảo đảm tuyệt đối** rằng mọi đầu ra của LLM luôn hợp lệ, vì LLM là hệ thống xác suất và người dùng có thể nhập dữ liệu bất thường. Muốn loại bỏ hoàn toàn khả năng lỗi parse biến thành HTTP 500, backend phải kết hợp thêm:

- Mô tả trường ngày trong JSON Schema hoặc `@ToolParam` với định dạng ISO `yyyy-MM-dd`.
- Dùng kiểu `LocalDate` cho request nếu phiên bản/bộ chuyển đổi đang dùng hỗ trợ tốt kiểu này.
- Validate `checkInDate`, `checkOutDate` và quan hệ `checkOutDate > checkInDate` trước khi truy vấn.
- Bắt `DateTimeParseException` và trả về HTTP 400 hoặc yêu cầu người dùng nhập lại, không để exception thoát thành HTTP 500.
- Viết test cho các trường hợp qua nửa đêm, cuối tháng, cuối năm và năm nhuận.

Vì vậy, kết luận chính xác là: **System Prompt động loại bỏ lỗi do thiếu mốc tham chiếu và giảm mạnh arguments sai định dạng; validation cùng exception handling mới là lớp bảo đảm không crash API.**

## Tài liệu tham khảo

- [Spring AI Reference - ChatClient](https://docs.spring.io/spring-ai/reference/api/chatclient.html)
- [Spring AI Reference - Tool Calling](https://docs.spring.io/spring-ai/reference/api/tools.html)

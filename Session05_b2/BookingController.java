import java.time.LocalDate;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/booking")
public class BookingController {

    private static final String SYSTEM_PROMPT = """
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
              Ví dụ: nhận phòng 2026-08-19 trong 3 ngày thì trả phòng
              vào 2026-08-22.

            # RÀNG BUỘC KHI GỌI TOOL
            - Tuyệt đối không truyền các chuỗi tương đối như "hôm nay",
              "ngày mai", "tomorrow", "3 ngày" vào tham số ngày của tool.
            - checkInDate và checkOutDate phải là ngày hợp lệ theo lịch.
            - checkOutDate phải sau checkInDate.
            - Không suy đoán ngày nếu câu nói của khách có nhiều cách hiểu.

            # ĐỊNH DẠNG THAM SỐ TOOL
            Khi gọi getRoomAvailability, arguments phải có dạng:
            checkInDate: yyyy-MM-dd
            checkOutDate: yyyy-MM-dd
            roomType: tên loại phòng mà khách yêu cầu

            Chỉ gửi giá trị ngày tuyệt đối theo đúng yyyy-MM-dd, không kèm giờ,
            múi giờ hoặc lời giải thích trong các trường ngày.
            """;

    private final ChatClient chatClient;

    public BookingController(ChatClient.Builder builder,
                             BookingService bookingService) {
        this.chatClient = builder
                .defaultTools(bookingService)
                .build();
    }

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
}

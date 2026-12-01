package vn.rikkei.cinemabox.common;

/** Ném ra khi vi phạm ràng buộc duy nhất (ví dụ trùng email). GlobalExceptionHandler chuyển thành 409 CONFLICT. */
public class DuplicateException extends RuntimeException {

    public DuplicateException(String message) {
        super(message);
    }
}

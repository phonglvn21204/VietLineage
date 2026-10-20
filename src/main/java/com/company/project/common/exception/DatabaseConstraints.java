package com.company.project.common.exception;

import org.springframework.dao.DataIntegrityViolationException;

import java.sql.SQLException;

/** Nhận diện lỗi ràng buộc DB để service không phải xử lý mã SQLSTATE trực tiếp. */
public final class DatabaseConstraints {
    private static final String FOREIGN_KEY_VIOLATION = "23503";
    private static final String H2_REFERENTIAL_INTEGRITY_VIOLATION = "23506";

    private DatabaseConstraints() {}

    /**
     * Chỉ nhận lỗi khóa ngoại được PostgreSQL/H2 báo bằng SQLSTATE.
     * Không coi lỗi trùng khóa, NOT NULL hoặc lỗi không có SQLSTATE là lỗi tham chiếu.
     */
    public static boolean isForeignKeyViolation(DataIntegrityViolationException exception) {
        if (!(exception.getMostSpecificCause() instanceof SQLException sqlException)) {
            return false;
        }
        String sqlState = sqlException.getSQLState();
        return FOREIGN_KEY_VIOLATION.equals(sqlState)
                || H2_REFERENTIAL_INTEGRITY_VIOLATION.equals(sqlState);
    }
}

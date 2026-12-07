package ru.mirea.computerservice.backend.security;

import org.junit.jupiter.api.Test;
import ru.mirea.computerservice.backend.error.BadRequestException;
import static org.junit.jupiter.api.Assertions.*;

class PasswordPolicyTest {
    private final PasswordPolicy policy = new PasswordPolicy();

    @Test
    void checksComplexityAccountNameAndBcryptByteLimit() {
        assertDoesNotThrow(() -> policy.validate("Strong-Password123!", "user@example.test"));
        for (String value : new String[]{"short", "longpassword123!", "LONGPASSWORD123!", "LongPasswordOnly!", "LongPassword123", "User-Password123!", "Яя1!".repeat(19)}) {
            assertThrows(BadRequestException.class, () -> policy.validate(value, "user@example.test"));
        }
    }
}

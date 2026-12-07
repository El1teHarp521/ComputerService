package ru.mirea.computerservice.backend.service;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import ru.mirea.computerservice.backend.domain.*;
import ru.mirea.computerservice.backend.error.BadRequestException;
import static org.junit.jupiter.api.Assertions.*;

class DomainRulesTest {
    @Test
    void normalizesClientAndCost() {
        assertEquals("Ёлкин Иван Петрович", Validation.personName(" ёлКИН  иван ПЕТРОВИЧ "));
        assertEquals("+79991234567", Validation.phone("8 (999) 123-45-67"));
        assertNull(Validation.emailOrNull(" "));
        assertEquals("box@ya.ru", Validation.emailOrNull(" BOX@YA.RU "));
        assertThrows(BadRequestException.class, () -> Validation.personName("Иван Петров"));
        assertThrows(BadRequestException.class, () -> Validation.phone("+74991234567"));
        assertThrows(BadRequestException.class, () -> Validation.emailOrNull("box@example.com"));
        assertEquals(new BigDecimal("99999999.99"), Validation.cost(new BigDecimal("99999999.990")));
        for (String bad : new String[]{"-1", "0.001", "100000000"})
            assertThrows(BadRequestException.class, () -> Validation.cost(new BigDecimal(bad)));
    }

    @Test
    void evaluatesRiskInOrder() {
        var risk = new ServiceRiskCalculator();
        assertEquals(ServiceRiskLevel.NOT_APPLICABLE, risk.calculate(RequestStatus.DONE, Priority.URGENT));
        assertEquals(ServiceRiskLevel.NOT_APPLICABLE, risk.calculate(RequestStatus.CANCELLED, Priority.HIGH));
        assertEquals(ServiceRiskLevel.CRITICAL, risk.calculate(RequestStatus.WAITING_PARTS, Priority.URGENT));
        assertEquals(ServiceRiskLevel.HIGH, risk.calculate(RequestStatus.WAITING_PARTS, Priority.HIGH));
        assertEquals(ServiceRiskLevel.HIGH, risk.calculate(RequestStatus.NEW, Priority.URGENT));
        assertEquals(ServiceRiskLevel.MEDIUM, risk.calculate(RequestStatus.WAITING_PARTS, Priority.NORMAL));
        assertEquals(ServiceRiskLevel.LOW, risk.calculate(RequestStatus.NEW, Priority.LOW));
    }
}

package com.vigo_be.modules.finance.dto.request;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vigo_be.modules.template.dto.request.CreateTripFromTemplateRequest;
import com.vigo_be.modules.template.dto.request.SaveItineraryTemplateRequest;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FinancialAmountRequestValidationTest {

    private static final ValidatorFactory VALIDATOR_FACTORY = Validation.buildDefaultValidatorFactory();
    private static final Validator VALIDATOR = VALIDATOR_FACTORY.getValidator();

    private final ObjectMapper objectMapper = new ObjectMapper();

    @AfterAll
    static void closeValidatorFactory() {
        VALIDATOR_FACTORY.close();
    }

    @Test
    void rejectsFractionalTemplateBudgetButAllowsWholeVndBudget() throws Exception {
        String fractionalJson = """
                {
                  "name": "Weekend trip",
                  "destination": "Da Nang",
                  "durationDays": 1,
                  "estimatedBudget": 1.5,
                  "tags": [],
                  "days": [{"dayNumber": 1, "activities": []}]
                }
                """;
        String wholeJson = fractionalJson.replace("1.5", "0");

        SaveItineraryTemplateRequest fractional = objectMapper.readValue(
                fractionalJson, SaveItineraryTemplateRequest.class);
        SaveItineraryTemplateRequest whole = objectMapper.readValue(
                wholeJson, SaveItineraryTemplateRequest.class);

        assertEquals(new BigDecimal("1.5"), fractional.estimatedBudget());
        assertHasViolation(fractional, "estimatedBudget");
        assertNoViolation(whole, "estimatedBudget");
    }

    @Test
    void rejectsFractionalExpenseAmountInsteadOfTruncatingJsonNumber() throws Exception {
        String json = """
                {"description":"Lunch", "amount":1000.5, "splitMethod":"EQUAL"}
                """;

        CreateExpenseRequest request = objectMapper.readValue(json, CreateExpenseRequest.class);

        assertEquals(new BigDecimal("1000.5"), request.getAmount());
        assertHasViolation(request, "amount");
    }

    @Test
    void acceptsExpenseAmountsUpToOneTrillionVndAndRejectsOneDongAboveIt() throws Exception {
        CreateExpenseRequest belowLimit = readExpenseRequest("999999999999");
        CreateExpenseRequest atLimit = readExpenseRequest("1000000000000");
        CreateExpenseRequest aboveLimit = readExpenseRequest("1000000000001");

        assertNoViolation(belowLimit, "amount");
        assertNoViolation(atLimit, "amount");
        assertHasViolation(aboveLimit, "amount");
    }

    @Test
    void rejectsFractionalSettlementAmountInsteadOfTruncatingJsonNumber() throws Exception {
        String json = """
                {"toMemberId":"64b000000000000000000043", "amount":100.5}
                """;

        CreateSettlementRequest request = objectMapper.readValue(json, CreateSettlementRequest.class);

        assertEquals(new BigDecimal("100.5"), request.getAmount());
        assertHasViolation(request, "amount");
    }

    @Test
    void rejectsFractionalBudgetWhenCopyingTemplateToTrip() {
        CreateTripFromTemplateRequest request = new CreateTripFromTemplateRequest(
                "Weekend trip", LocalDate.of(2027, 1, 1), new BigDecimal("1.5"));

        assertHasViolation(request, "estimatedBudget");
    }

    private <T> void assertHasViolation(T request, String fieldName) {
        assertTrue(VALIDATOR.validate(request).stream()
                .anyMatch(violation -> violation.getPropertyPath().toString().equals(fieldName)));
    }

    private <T> void assertNoViolation(T request, String fieldName) {
        assertFalse(VALIDATOR.validate(request).stream()
                .anyMatch(violation -> violation.getPropertyPath().toString().equals(fieldName)));
    }

    private CreateExpenseRequest readExpenseRequest(String amount) throws Exception {
        String json = """
                {"description":"Lunch", "amount":%s, "splitMethod":"EQUAL"}
                """.formatted(amount);
        return objectMapper.readValue(json, CreateExpenseRequest.class);
    }
}

package com.bms.common.exception;

import java.util.Locale;

import org.springframework.http.HttpStatus;

/**
 * Every refusal the API can send. The code is a contract: lower-case, stable,
 * never given a new meaning once released. The client maps it to its own words;
 * the message is English, for developers, and never shown to a user.
 *
 * <p>The list is mirrored in {@code frontend/src/app/i18n/error-codes.json},
 * which {@code ErrorCodesFileTest} keeps equal to it.
 */
public enum ErrorCode {

    // Answers of the framework, chosen by status.
    BAD_REQUEST(HttpStatus.BAD_REQUEST, "The request is not valid"),
    NOT_SIGNED_IN(HttpStatus.UNAUTHORIZED, "Sign in first"),
    FORBIDDEN(HttpStatus.FORBIDDEN, "Not allowed"),
    NOT_FOUND(HttpStatus.NOT_FOUND, "Nothing is at this address"),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "This method is not allowed here"),
    NOT_ACCEPTABLE(HttpStatus.NOT_ACCEPTABLE, "No acceptable representation"),
    PAYLOAD_TOO_LARGE(HttpStatus.CONTENT_TOO_LARGE, "The request is too large"),
    UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "The content type is not supported"),
    VALIDATION_ERROR(HttpStatus.UNPROCESSABLE_CONTENT, "The request payload is not valid"),
    INVALID_SORT(HttpStatus.BAD_REQUEST, "The list cannot be sorted that way"),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "Something went wrong"),
    SERVICE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "The service is unavailable"),

    // A record that does not exist or belongs to someone else; extra: id.
    BUILDING_NOT_FOUND(HttpStatus.NOT_FOUND, "Building not found"),
    APARTMENT_NOT_FOUND(HttpStatus.NOT_FOUND, "Apartment not found"),
    TENANT_NOT_FOUND(HttpStatus.NOT_FOUND, "Tenant not found"),
    EXPENSE_NOT_FOUND(HttpStatus.NOT_FOUND, "Expense not found"),
    INVOICE_NOT_FOUND(HttpStatus.NOT_FOUND, "Invoice not found"),
    ASSISTANT_NOT_FOUND(HttpStatus.NOT_FOUND, "Assistant assignment not found"),
    ACCOUNT_NOT_FOUND(HttpStatus.NOT_FOUND, "Account not found"),
    ANNOUNCEMENT_NOT_FOUND(HttpStatus.NOT_FOUND, "Announcement not found"),

    // The account, its standing and its permissions.
    ACCESS_DENIED(HttpStatus.FORBIDDEN, "Missing permission for this data"),
    SUBSCRIPTION_EXPIRED(HttpStatus.FORBIDDEN, "The subscription has expired; the data is read only"),
    ACCOUNT_SUSPENDED(HttpStatus.FORBIDDEN, "This account is suspended"),
    PASSWORD_MUST_CHANGE(HttpStatus.FORBIDDEN, "The account has to choose its own password first"),
    IDENTITY_PROVIDER_UNAVAILABLE(HttpStatus.BAD_GATEWAY, "The identity provider cannot be used"),
    REGISTRATION_TOO_MANY(HttpStatus.TOO_MANY_REQUESTS, "Too many sign ups from this address"),
    ACCOUNT_EXISTS(HttpStatus.UNPROCESSABLE_CONTENT, "An account already exists for this email"),
    PASSWORD_POLICY(HttpStatus.UNPROCESSABLE_CONTENT, "The password is refused by the password policy"),
    PASSWORD_CURRENT(HttpStatus.UNPROCESSABLE_CONTENT, "The current password is wrong"),
    PASSWORD_ACCOUNT_NOT_READY(HttpStatus.UNPROCESSABLE_CONTENT, "The account has a required action left"),
    ASSISTANT_SELF(HttpStatus.UNPROCESSABLE_CONTENT, "An owner cannot be their own assistant"),
    ASSISTANT_NOT_ASSISTANT(HttpStatus.UNPROCESSABLE_CONTENT, "That account cannot be an assistant"),
    ASSISTANT_NOT_MANAGED(HttpStatus.UNPROCESSABLE_CONTENT, "Only the assistant's creator resets its password"),

    // Business rules on the owner's records.
    SUBSCRIPTION_RANGE(HttpStatus.UNPROCESSABLE_CONTENT, "A period cannot end before it starts"),
    ANNOUNCEMENT_RANGE(HttpStatus.UNPROCESSABLE_CONTENT, "An announcement has to end after it starts"),
    APARTMENT_DUPLICATE_LABEL(HttpStatus.UNPROCESSABLE_CONTENT, "The apartment label is taken in this building"),
    TENANT_HAS_ISSUED_INVOICES(HttpStatus.UNPROCESSABLE_CONTENT, "The tenant has issued invoices"),
    APARTMENT_HAS_ISSUED_INVOICES(HttpStatus.UNPROCESSABLE_CONTENT, "The apartment has issued invoices"),
    BUILDING_HAS_ISSUED_INVOICES(HttpStatus.UNPROCESSABLE_CONTENT, "The building has issued invoices"),
    BUILDING_HAS_EXPENSES(HttpStatus.UNPROCESSABLE_CONTENT, "The building has recorded expenses"),
    EXPENSE_APARTMENT_NOT_IN_BUILDING(HttpStatus.UNPROCESSABLE_CONTENT,
            "The apartment does not belong to the building"),
    INVOICE_PERIOD_ORDER(HttpStatus.UNPROCESSABLE_CONTENT, "The period ends before it starts"),
    INVOICE_DUE_BEFORE_ISSUE(HttpStatus.UNPROCESSABLE_CONTENT, "The due date is before the issue date"),
    INVOICE_TRANSITION(HttpStatus.UNPROCESSABLE_CONTENT, "The invoice cannot take that status"),
    INVOICE_DELETE_DRAFT_ONLY(HttpStatus.UNPROCESSABLE_CONTENT, "Only a draft invoice can be deleted"),
    INVOICE_LINES_REQUIRED(HttpStatus.UNPROCESSABLE_CONTENT, "This invoice type needs at least one line"),
    REPORT_DATE_ORDER(HttpStatus.UNPROCESSABLE_CONTENT, "The report ends before it starts"),
    REPORT_RANGE_TOO_LONG(HttpStatus.UNPROCESSABLE_CONTENT, "A report covers at most one year"),
    METRICS_DAYS(HttpStatus.UNPROCESSABLE_CONTENT, "Metrics cover 7, 30, 90 or 365 days"),
    TENANT_ACTIVE_EXISTS(HttpStatus.UNPROCESSABLE_CONTENT, "The apartment already has an active tenant"),
    TENANT_LEASE_ORDER(HttpStatus.UNPROCESSABLE_CONTENT, "The lease ends before it starts");

    private final HttpStatus status;
    private final String message;

    ErrorCode(HttpStatus status, String message) {
        this.status = status;
        this.message = message;
    }

    public HttpStatus status() {
        return status;
    }

    public String message() {
        return message;
    }

    /** The code as the API sends it: {@code building_not_found}. */
    public String code() {
        return name().toLowerCase(Locale.ROOT);
    }
}

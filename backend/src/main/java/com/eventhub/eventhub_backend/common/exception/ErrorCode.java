package com.eventhub.eventhub_backend.common.exception;


import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public enum ErrorCode {

    SUCCESS(1000, "Success", HttpStatus.OK),

    USER_EXISTED(1001, "User already exists", HttpStatus.CONFLICT),

    USER_NOT_FOUND(1002, "User not found", HttpStatus.NOT_FOUND),

    INVALID_PASSWORD(1003, "Invalid password", HttpStatus.UNAUTHORIZED),

    UNAUTHENTICATED(1004, "Unauthenticated", HttpStatus.UNAUTHORIZED),

    UNAUTHORIZED(1005, "You do not have permission", HttpStatus.FORBIDDEN),

    INVALID_REQUEST(1006, "Invalid request", HttpStatus.BAD_REQUEST),

    VALIDATION_ERROR(1007, "Validation failed", HttpStatus.BAD_REQUEST),

    RESOURCE_NOT_FOUND(1008, "Resource not found", HttpStatus.NOT_FOUND),

    METHOD_NOT_ALLOWED(1009, "HTTP method not allowed", HttpStatus.METHOD_NOT_ALLOWED),

    EVENT_NOT_FOUND(1010, "Event not found", HttpStatus.NOT_FOUND),

    EVENT_CANNOT_BE_UPDATED(1011, "Event cannot be updated in its current status", HttpStatus.BAD_REQUEST),

    TICKET_TYPE_ALREADY_EXIST(1012, "Ticket type already exists", HttpStatus.CONFLICT),

    TICKET_TYPE_NOT_FOUND(1013,"Ticket type not found",HttpStatus.NOT_FOUND),

    BOOKING_NOT_FOUND(1014, "Booking not found", HttpStatus.NOT_FOUND),

    TICKET_NOT_FOUND(1015, "Ticket not found", HttpStatus.NOT_FOUND),

    BOOKING_NOT_PAYABLE(1016, "Booking can no longer be paid", HttpStatus.BAD_REQUEST),

    PAYMENT_WINDOW_TOO_SHORT(1017, "Booking hold expires too soon to start a new payment", HttpStatus.BAD_REQUEST),

    TICKET_LIMIT_EXCEEDED(1018, "Ticket limit per customer for this event exceeded", HttpStatus.BAD_REQUEST),

    PENDING_BOOKING_EXISTS(1019, "You already have a booking awaiting payment for this event", HttpStatus.CONFLICT),

    BOOKING_TEMPORARILY_BLOCKED(1020, "Too many unpaid bookings expired recently; try again later", HttpStatus.FORBIDDEN),

    TOO_MANY_REQUESTS(1021, "Too many requests; slow down", HttpStatus.TOO_MANY_REQUESTS),

    CHECK_IN_UNDO_NOT_ALLOWED(1022, "This check-in can no longer be undone", HttpStatus.BAD_REQUEST),

    STAFF_INVITE_INVALID(1023, "Staff invitation is invalid or has expired", HttpStatus.BAD_REQUEST),

    STAFF_INVITE_EMAIL_MISMATCH(1024, "Sign in with the email address that received this invitation", HttpStatus.FORBIDDEN),

    TICKET_NOT_REISSUABLE(1025, "Only valid tickets can get a new QR code", HttpStatus.BAD_REQUEST),

    PAYMENT_AMOUNT_MISMATCH(1026, "Amount does not match the booking total", HttpStatus.BAD_REQUEST),

    REFUND_NOT_ALLOWED(1027, "This booking cannot be refunded", HttpStatus.BAD_REQUEST),

    REFUND_INVALID_STATE(1028, "This refund cannot be changed in its current status", HttpStatus.CONFLICT),

    EVENT_CANCELLATION_OPEN(1029, "This event already has an open cancellation request", HttpStatus.CONFLICT),

    EVENT_CANCELLATION_INVALID_STATE(1030, "This cancellation request cannot be changed in its current status", HttpStatus.CONFLICT),

    TICKET_SALE_NOT_STARTED(1031, "Ticket sales for this ticket type have not started yet", HttpStatus.BAD_REQUEST),

    TICKET_SALE_ENDED(1032, "Ticket sales for this ticket type have ended", HttpStatus.BAD_REQUEST),

    TICKET_SALE_PAUSED(1033, "Ticket sales for this ticket type are paused", HttpStatus.BAD_REQUEST),

    EVENT_HAS_NO_TICKET_TYPES(1034, "Add at least one ticket type on sale before publishing", HttpStatus.BAD_REQUEST),

    TICKETS_RESERVED_FOR_WAITLIST(1035, "Released tickets are being offered to the waitlist first", HttpStatus.CONFLICT),

    NOT_ENOUGH_TICKETS(1036, "Not enough tickets left", HttpStatus.CONFLICT),

    TICKET_QUANTITY_BELOW_RESERVED(1037, "Quantity cannot be lower than tickets sold, held and offered to the waitlist", HttpStatus.BAD_REQUEST),

    TICKET_TYPE_IN_USE(1038, "Ticket type already has bookings; hide it or pause sales instead", HttpStatus.CONFLICT),

    CONCURRENT_UPDATE(1039, "This item was changed by someone else; reload and try again", HttpStatus.CONFLICT),

    INVALID_CREDENTIALS(1040, "Invalid email or password", HttpStatus.UNAUTHORIZED),

    INTERNAL_SERVER_ERROR(9999, "Internal server error", HttpStatus.INTERNAL_SERVER_ERROR);


    private final int code;
    private final String message;
    private final HttpStatus httpStatus;

    ErrorCode(int code, String message, HttpStatus httpStatus) {
        this.code = code;
        this.message = message;
        this.httpStatus = httpStatus;
    }
}

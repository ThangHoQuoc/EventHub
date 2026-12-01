package com.eventhub.eventhub_backend.ticket.mapper;


import com.eventhub.eventhub_backend.ticket.dto.request.CreateTicketTypeRequest;
import com.eventhub.eventhub_backend.ticket.dto.request.UpdateTicketTypeRequest;
import com.eventhub.eventhub_backend.ticket.dto.response.TicketTypeResponse;
import com.eventhub.eventhub_backend.ticket.entity.TicketType;
import org.mapstruct.*;

@Mapper(componentModel = "spring")
public interface TicketTypeMapper {

    @Mapping(source = "event.id", target = "eventId")
    @Mapping(target = "availableQuantity", expression = "java(calculateAvailableQuantity(ticketType))")
    @Mapping(target = "saleStatus", expression = "java(saleStatus(ticketType))")
    TicketTypeResponse toTicketTypeResponse(TicketType ticketType);

    TicketType toTicketType(CreateTicketTypeRequest createTicketTypeRequest);

    @BeanMapping(nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
    void updateTicketType(@MappingTarget TicketType ticketType, UpdateTicketTypeRequest request);

    default Integer calculateAvailableQuantity(TicketType ticketType) {
        if (ticketType.getQuantity() == null || ticketType.getSoldQuantity() == null) {
            return null;
        }

        return ticketType.publicAvailable();
    }

    default String saleStatus(TicketType ticketType) {
        com.eventhub.eventhub_backend.common.exception.ErrorCode blocked = ticketType.saleBlockedReason(java.time.Instant.now());
        if (blocked == null) return "ON_SALE";
        return switch (blocked) {
            case TICKET_SALE_PAUSED -> "PAUSED";
            case TICKET_SALE_NOT_STARTED -> "NOT_STARTED";
            default -> "ENDED";
        };
    }
}

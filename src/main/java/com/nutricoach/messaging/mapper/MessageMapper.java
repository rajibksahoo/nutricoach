package com.nutricoach.messaging.mapper;

import com.nutricoach.messaging.dto.MessageResponse;
import com.nutricoach.messaging.dto.SavedReplyResponse;
import com.nutricoach.messaging.dto.ScheduledMessageResponse;
import com.nutricoach.messaging.entity.Message;
import com.nutricoach.messaging.entity.ScheduledMessage;
import com.nutricoach.messaging.entity.SavedReply;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface MessageMapper {

    @Mapping(target = "read", expression = "java(message.getReadAt() != null)")
    @Mapping(target = "sentAt", source = "message.createdAt")
    @Mapping(target = "attachment", source = "attachment")
    MessageResponse toResponse(Message message, MessageResponse.Attachment attachment);

    SavedReplyResponse toResponse(SavedReply reply);

    ScheduledMessageResponse toResponse(ScheduledMessage message, String clientName);
}

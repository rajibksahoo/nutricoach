package com.nutricoach.notifications.mapper;

import com.nutricoach.notifications.dto.PushDeviceResponse;
import com.nutricoach.notifications.entity.PushDevice;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface PushDeviceMapper {

    PushDeviceResponse toResponse(PushDevice device);
}

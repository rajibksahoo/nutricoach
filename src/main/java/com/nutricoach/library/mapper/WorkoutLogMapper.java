package com.nutricoach.library.mapper;

import com.nutricoach.library.dto.LoggedSetResponse;
import com.nutricoach.library.dto.PersonalBestResponse;
import com.nutricoach.library.entity.ClientWorkoutSet;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface WorkoutLogMapper {

    LoggedSetResponse toLoggedSet(ClientWorkoutSet set);

    @Mapping(target = "date", source = "set.performedOn")
    PersonalBestResponse toPersonalBest(ClientWorkoutSet set, String exerciseName);
}

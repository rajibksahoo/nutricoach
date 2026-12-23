package com.nutricoach.library.mapper;

import com.nutricoach.library.dto.ExerciseResponse;
import com.nutricoach.library.entity.Exercise;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface ExerciseMapper {

    @Mapping(target = "builtIn", expression = "java(exercise.getCoachId() == null)")
    ExerciseResponse toResponse(Exercise exercise);
}

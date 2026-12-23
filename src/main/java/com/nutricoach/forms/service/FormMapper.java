package com.nutricoach.forms.service;

import com.nutricoach.forms.dto.ClientFormResponse;
import com.nutricoach.forms.dto.FormResponse;
import com.nutricoach.forms.entity.ClientForm;
import com.nutricoach.forms.entity.Form;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface FormMapper {

    FormResponse toResponse(Form form);

    ClientFormResponse toResponse(ClientForm form);
}

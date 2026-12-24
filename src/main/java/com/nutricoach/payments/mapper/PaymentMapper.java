package com.nutricoach.payments.mapper;

import com.nutricoach.payments.dto.MyPaymentsResponse;
import com.nutricoach.payments.dto.PackageResponse;
import com.nutricoach.payments.dto.PaymentResponse;
import com.nutricoach.payments.entity.ClientPayment;
import com.nutricoach.payments.entity.CoachPackage;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface PaymentMapper {

    PackageResponse toResponse(CoachPackage coachPackage);

    PaymentResponse toResponse(ClientPayment payment, String clientName);

    MyPaymentsResponse.MyPayment toMyPayment(ClientPayment payment, String upiLink);
}

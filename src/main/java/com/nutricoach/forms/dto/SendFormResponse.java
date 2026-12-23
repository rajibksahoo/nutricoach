package com.nutricoach.forms.dto;

/** @param alreadyWaiting clients left out because they have not filled in this form from last time yet */
public record SendFormResponse(int sent, int alreadyWaiting) {}

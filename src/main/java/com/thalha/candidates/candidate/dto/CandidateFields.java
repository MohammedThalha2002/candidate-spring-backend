package com.thalha.candidates.candidate.dto;

import com.thalha.candidates.candidate.CandidateStatus;

import java.math.BigDecimal;
import java.util.Set;

public interface CandidateFields {

    String PHONE_REGEX = "^\\+?[0-9 ()-]{7,20}$";
    String PHONE_MESSAGE = "must be a valid phone number";
    int MAX_SKILLS = 50;

    String firstName();

    String lastName();

    String email();

    String phone();

    String currentTitle();

    String currentCompany();

    String location();

    BigDecimal experienceYears();

    Integer noticePeriodDays();

    CandidateStatus status();

    Set<String> skills();
}

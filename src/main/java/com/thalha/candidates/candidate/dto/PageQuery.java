package com.thalha.candidates.candidate.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;

public record PageQuery(
        @Min(0) @Max(10_000) Integer page,
        @Min(1) @Max(100) Integer size,
        @Pattern(regexp = "^[A-Za-z]+(,(asc|desc|ASC|DESC))?$", message = "must look like field or field,asc or field,desc")
        String sort
) {

    public static final int DEFAULT_SIZE = 20;

    public int pageOrDefault() {
        return page == null ? 0 : page;
    }

    public int sizeOrDefault() {
        return size == null ? DEFAULT_SIZE : size;
    }
}

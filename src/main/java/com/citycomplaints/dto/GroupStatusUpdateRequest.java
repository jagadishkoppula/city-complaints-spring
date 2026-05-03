package com.citycomplaints.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

@Data
public class GroupStatusUpdateRequest {

    @NotBlank
    @Pattern(regexp = "^(open|in_progress|resolved)$")
    private String status;
}

package com.citycomplaints.dto;

import java.util.List;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class ComplaintCreateRequest {

    @NotBlank
    @Size(max = 50)
    private String category;

    private String title;

    @NotBlank
    @Size(min = 10)
    private String description;

    @NotNull
    @Min(-90) @Max(90)
    private Double latitude;

    @NotNull
    @Min(-180) @Max(180)
    private Double longitude;

    private String address;

    private List<String> photoUrls = List.of();

    @Email
    private String submitterEmail;
}

package com.edgefromzero.identity.role.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** The roles an account should hold; MEMBER is added when missing. */
record RolesRequest(@NotNull @Size(max = 4) List<@NotBlank String> roles) {}

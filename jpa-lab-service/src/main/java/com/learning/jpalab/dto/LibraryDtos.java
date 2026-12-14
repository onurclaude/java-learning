package com.learning.jpalab.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Set;

public final class LibraryDtos {

    private LibraryDtos() {
    }

    public record CreateName(@NotBlank @Size(max = 150) String name) {
    }

    public record NameResponse(Long id, String name) {
    }

    public record CreateBook(
            @NotBlank @Size(max = 200) String title,
            @NotBlank @Size(max = 20) String isbn,
            @NotNull @Positive Long publisherId,
            @NotEmpty @Size(max = 30) Set<@NotNull @Positive Long> authorIds,
            @NotNull @Positive Integer totalCopies
    ) {
    }

    public record UpdateTitle(@NotBlank @Size(max = 200) String title) {
    }

    public record BookResponse(
            Long id,
            String title,
            String isbn,
            NameResponse publisher,
            List<NameResponse> authors,
            int totalCopies,
            int availableCopies,
            long version
    ) {
    }

    public record CreateMember(
            @NotBlank @Size(max = 150) String name,
            @NotBlank @Email @Size(max = 200) String email,
            @NotBlank @Size(max = 40) String phone,
            @NotBlank @Size(max = 250) String address
    ) {
    }

    public record UpdateProfile(
            @NotBlank @Size(max = 40) String phone,
            @NotBlank @Size(max = 250) String address
    ) {
    }

    public record MemberResponse(Long id, String name, String email, String phone, String address) {
    }

    public record CreateLoan(@NotNull @Positive Long memberId, @NotNull @Positive Long bookId) {
    }

    public record LoanResponse(
            Long id,
            Long memberId,
            String memberName,
            Long bookId,
            String bookTitle,
            Instant borrowedAt,
            Instant returnedAt
    ) {
    }

    public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {
    }
}

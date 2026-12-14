package com.learning.jpalab.controller;

import com.learning.jpalab.dto.LibraryDtos.*;
import com.learning.jpalab.service.LoanService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/library")
public class LoanController {

    private final LoanService service;

    public LoanController(LoanService service) {
        this.service = service;
    }

    @GetMapping("/loans")
    public PageResponse<LoanResponse> loans(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return service.loans(page, size);
    }

    @PostMapping("/loans")
    @ResponseStatus(HttpStatus.CREATED)
    public LoanResponse borrow(@Valid @RequestBody CreateLoan request) {
        return service.borrow(request);
    }

    @PutMapping("/loans/{id}/return")
    public LoanResponse returnBook(@PathVariable Long id) {
        return service.returnBook(id);
    }
}

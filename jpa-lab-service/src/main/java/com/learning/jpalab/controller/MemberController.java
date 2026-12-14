package com.learning.jpalab.controller;

import com.learning.jpalab.dto.LibraryDtos.*;
import com.learning.jpalab.service.MemberService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/library")
public class MemberController {

    private final MemberService service;

    public MemberController(MemberService service) {
        this.service = service;
    }

    @GetMapping("/members")
    public PageResponse<MemberResponse> members(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return service.members(page, size);
    }

    @GetMapping("/members/{id}")
    public MemberResponse member(@PathVariable Long id) {
        return service.member(id);
    }

    @PostMapping("/members")
    @ResponseStatus(HttpStatus.CREATED)
    public MemberResponse createMember(@Valid @RequestBody CreateMember request) {
        return service.createMember(request);
    }

    @PutMapping("/members/{id}/profile")
    public MemberResponse updateProfile(@PathVariable Long id, @Valid @RequestBody UpdateProfile request) {
        return service.updateProfile(id, request);
    }
}

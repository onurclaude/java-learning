package com.learning.jpalab.service;

import com.learning.jpalab.dto.LibraryDtos.*;
import com.learning.jpalab.entity.Member;
import com.learning.jpalab.entity.MemberProfile;
import com.learning.jpalab.repository.MemberRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class MemberService {

    private final MemberRepository members;

    public MemberService(MemberRepository members) {
        this.members = members;
    }

    public PageResponse<MemberResponse> members(int page, int size) {
        return PageSupport.response(members.findPageWithProfile(PageSupport.page(page, size)).map(this::response));
    }

    public MemberResponse member(Long id) {
        return response(findMember(id));
    }

    @Transactional
    public MemberResponse createMember(CreateMember request) {
        MemberProfile profile = new MemberProfile(request.phone().trim(), request.address().trim());
        Member member = new Member(request.name().trim(), request.email().trim(), profile);

        // CascadeType.PERSIST stores the profile and member in the same transaction.
        return response(members.save(member));
    }

    @Transactional
    public MemberResponse updateProfile(Long id, UpdateProfile request) {
        Member member = findMember(id);
        member.getProfile().setPhone(request.phone().trim());
        member.getProfile().setAddress(request.address().trim());
        return response(member);
    }

    private Member findMember(Long id) {
        return members.findWithProfile(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Member not found"));
    }

    private MemberResponse response(Member member) {
        return new MemberResponse(
                member.getId(),
                member.getName(),
                member.getEmail(),
                member.getProfile().getPhone(),
                member.getProfile().getAddress()
        );
    }
}

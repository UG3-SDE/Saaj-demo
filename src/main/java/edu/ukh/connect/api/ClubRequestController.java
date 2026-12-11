package edu.ukh.connect.api;

import edu.ukh.connect.api.ClubRequestService.ClubRequestView;
import edu.ukh.connect.identity.IdentityService.SessionIdentity;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** REST endpoints for US-11 student club creation proposals and administrator approvals. */
@RestController
public class ClubRequestController {

    /** Request body for submitting a new student club proposal. */
    public record SubmitRequest(
            String name,
            String category,
            String shortDescription,
            String description) {
    }

    /** Request body for approving or rejecting a club proposal. */
    public record ReviewRequest(String reason) {}

    private final ClubRequestService service;

    /** Creates the controller backed by {@link ClubRequestService}. */
    public ClubRequestController(ClubRequestService service) {
        this.service = service;
    }

    /** Submits a new club creation request for the authenticated student. */
    @PostMapping("/api/club-requests")
    @ResponseStatus(HttpStatus.CREATED)
    public ClubRequestView submit(
            @AuthenticationPrincipal SessionIdentity principal,
            @RequestBody SubmitRequest request) {
        return service.submitRequest(
                principal.id(),
                request.name(),
                request.category(),
                request.shortDescription(),
                request.description());
    }

    /** Returns the authenticated student's submitted club proposals. */
    @GetMapping("/api/club-requests/mine")
    public List<ClubRequestView> mine(@AuthenticationPrincipal SessionIdentity principal) {
        return service.listForStudent(principal.id());
    }

    /** Returns all club proposals for authorized administrators. */
    @GetMapping("/api/admin/club-requests")
    public List<ClubRequestView> listForAdmin(@AuthenticationPrincipal SessionIdentity principal) {
        return service.listForAdmin(principal.id());
    }

    /** Approves a pending club proposal and creates the club with the requester as leader. */
    @PostMapping("/api/admin/club-requests/{id}/approve")
    public ClubRequestView approve(
            @AuthenticationPrincipal SessionIdentity principal,
            @PathVariable Long id,
            @RequestBody(required = false) ReviewRequest request) {
        return service.approve(principal.id(), id, request == null ? "" : request.reason());
    }

    /** Rejects a pending club proposal with a required review reason. */
    @PostMapping("/api/admin/club-requests/{id}/reject")
    public ClubRequestView reject(
            @AuthenticationPrincipal SessionIdentity principal,
            @PathVariable Long id,
            @RequestBody ReviewRequest request) {
        return service.reject(principal.id(), id, request == null ? "" : request.reason());
    }
}

package io.holbein.ephor.api.controller;

import io.holbein.ephor.api.auth.RequireAuth;
import io.holbein.ephor.api.directory.UserDirectoryProvider;
import io.holbein.ephor.api.dto.user.UserDirectoryCapabilities;
import io.holbein.ephor.api.entity.KnownUser;
import io.holbein.ephor.api.exception.ProblemType;
import io.holbein.ephor.api.exception.ResourceNotFoundException;
import io.holbein.ephor.api.model.enums.Permission;
import io.holbein.ephor.api.repositories.KnownUserRepository;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Slf4j
@RestController
@RequestMapping("/users")
@RequiredArgsConstructor
@Tag(name = "Users", description = "User directory and management")
@RequireAuth(permissions = {Permission.VIEW_VULNERABILITIES})
public class UsersController {

    private final KnownUserRepository knownUserRepository;
    private final UserDirectoryProvider userDirectoryProvider;

    @GetMapping
    @RequireAuth(permissions = {Permission.VIEW_ADMIN})
    public ResponseEntity<List<KnownUser>> listUsers() {
        return ResponseEntity.ok(knownUserRepository.findAll());
    }

    @GetMapping("/{username}")
    @RequireAuth(permissions = {Permission.VIEW_ADMIN})
    public ResponseEntity<KnownUser> getUser(@PathVariable String username) {
        return knownUserRepository.findById(username)
                .map(ResponseEntity::ok)
                .orElseThrow(() -> new ResourceNotFoundException(
                        ProblemType.RESOURCE_NOT_FOUND,
                        String.format("User '%s' not found", username)
                ));
    }

    @GetMapping("/capabilities")
    public ResponseEntity<UserDirectoryCapabilities> getCapabilities() {
        return ResponseEntity.ok(userDirectoryProvider.getCapabilities());
    }

    @GetMapping("/search")
    public ResponseEntity<List<KnownUser>> searchUsers(
            @RequestParam(name = "q", defaultValue = "") String query,
            @RequestParam(defaultValue = "10") int limit) {
        return ResponseEntity.ok(userDirectoryProvider.searchUsers(query, Math.min(limit, 50)));
    }
}

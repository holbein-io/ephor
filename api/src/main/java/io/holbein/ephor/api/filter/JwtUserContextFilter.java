package io.holbein.ephor.api.filter;

import io.holbein.ephor.api.auth.OidcProperties;
import io.holbein.ephor.api.auth.UserContext;
import io.holbein.ephor.api.auth.UserContextHolder;
import io.holbein.ephor.api.model.enums.Role;
import io.holbein.ephor.api.service.UserRegistryService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

@Slf4j
@RequiredArgsConstructor
public class JwtUserContextFilter extends OncePerRequestFilter {

    private static final String MDC_USER_KEY = "user";
    private static final List<String> SCANNER_ONLY = List.of(Role.SCANNER.getGroup());

    private final OidcProperties oidc;
    private final UserRegistryService userRegistryService;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        if (!(SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken authentication)) {
            filterChain.doFilter(request, response);
            return;
        }
        UserContext user = toUserContext(authentication.getToken());
        UserContextHolder.setContext(user);
        MDC.put(MDC_USER_KEY, user.username());
        try {
            // Machine clients are not people to assign work to.
            if (!user.groups().equals(SCANNER_ONLY)) {
                register(user);
            }
            filterChain.doFilter(request, response);
        } finally {
            UserContextHolder.clearContext();
            MDC.remove(MDC_USER_KEY);
        }
    }

    private UserContext toUserContext(Jwt jwt) {
        // Client credentials tokens may carry no username claim.
        String username = Stream.of(oidc.getUsernameClaim(), "azp", "sub")
                .map(jwt::getClaimAsString)
                .filter(value -> value != null && !value.isBlank())
                .findFirst()
                .orElseThrow();
        List<String> claimValues = Optional.ofNullable(jwt.getClaimAsStringList(oidc.getGroupsClaim())).orElse(List.of());
        return new UserContext(username, jwt.getClaimAsString("email"), oidc.groupsFor(claimValues), username);
    }

    private void register(UserContext user) {
        try {
            userRegistryService.registerOrUpdate(user);
        } catch (Exception e) {
            log.debug("User registry update failed (non-blocking)", e);
        }
    }
}

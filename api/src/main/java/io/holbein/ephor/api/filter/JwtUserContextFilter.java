package io.holbein.ephor.api.filter;

import io.holbein.ephor.api.auth.OidcProperties;
import io.holbein.ephor.api.auth.UserContext;
import io.holbein.ephor.api.auth.UserContextHolder;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.slf4j.MDC;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

@RequiredArgsConstructor
public class JwtUserContextFilter extends OncePerRequestFilter {

    private static final String MDC_USER_KEY = "user";

    private final OidcProperties oidc;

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
}


package vn.it4409.g16.product.security;

import java.io.IOException;
import java.util.List;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

public class InternalServiceTokenFilter extends OncePerRequestFilter {

    private final InternalTokenService internalTokenService;

    public InternalServiceTokenFilter(
            InternalTokenService internalTokenService
    ) {
        this.internalTokenService = internalTokenService;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {

        String providedToken = request.getHeader(
                internalTokenService.headerName()
        );

        if (!internalTokenService.isValid(providedToken)) {
            writeUnauthorized(response);
            return;
        }

        var authentication = UsernamePasswordAuthenticationToken.authenticated(
                "internal-service",
                null,
                List.of(new SimpleGrantedAuthority("INTERNAL_SERVICE"))
        );

        SecurityContextHolder.getContext().setAuthentication(authentication);

        filterChain.doFilter(request, response);
    }

    private static void writeUnauthorized(HttpServletResponse response)
            throws IOException {

        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");

        response.getWriter().write(
                "{\"code\":\"UNAUTHORIZED\","
                        + "\"message\":\"Internal service token không hợp lệ.\","
                        + "\"details\":[]}"
        );
    }
}

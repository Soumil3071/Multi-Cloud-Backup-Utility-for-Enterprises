package edu.cool.backup.controller;

import jakarta.servlet.*;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;

/**
 * Authentication filter enforcing user session on all private application routes.
 * MERN equivalent: Express authentication middleware (e.g., ensureAuthenticated).
 */
@WebFilter("/*")
public class AuthFilter implements Filter {

    private static final Logger log = LoggerFactory.getLogger(AuthFilter.class);

    @Override
    public void init(FilterConfig filterConfig) {
        log.info("AuthFilter initialized.");
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {

        HttpServletRequest httpRequest = (HttpServletRequest) request;
        HttpServletResponse httpResponse = (HttpServletResponse) response;

        String path = httpRequest.getRequestURI().substring(httpRequest.getContextPath().length());

        // Whitelist public resources
        if (isPublicPath(path)) {
            chain.doFilter(request, response);
            return;
        }

        // Check active session
        HttpSession session = httpRequest.getSession(false);
        boolean loggedIn = (session != null && session.getAttribute("user") != null);

        if (loggedIn) {
            chain.doFilter(request, response);
        } else {
            log.debug("Unauthorized access attempt to '{}', redirecting to /login", path);
            httpResponse.sendRedirect(httpRequest.getContextPath() + "/login");
        }
    }

    /**
     * Determines whether the requested URI is public.
     */
    public static boolean isPublicPath(String path) {
        if (path == null || path.isEmpty() || path.equals("/")) {
            return false;
        }
        return path.equals("/login") ||
                path.equals("/register") ||
                path.equals("/login.jsp") ||
                path.equals("/register.jsp") ||
                path.startsWith("/css/") ||
                path.startsWith("/js/") ||
                path.startsWith("/images/") ||
                path.endsWith("/favicon.ico");
    }

    @Override
    public void destroy() {
        // Cleanup if needed
    }
}


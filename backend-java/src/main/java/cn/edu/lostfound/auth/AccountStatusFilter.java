package cn.edu.lostfound.auth;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

public class AccountStatusFilter extends OncePerRequestFilter {
    private final JdbcTemplate jdbc;
    public AccountStatusFilter(JdbcTemplate jdbc) { this.jdbc=jdbc; }
    @Override
    protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain) throws ServletException,IOException {
        var auth=SecurityContextHolder.getContext().getAuthentication();
        if(auth!=null && auth.getPrincipal() instanceof AccountPrincipal user) {
            var states=jdbc.queryForList("SELECT status FROM users WHERE id=?",String.class,user.id());
            if(states.isEmpty() || !"ACTIVE".equals(states.getFirst())) {
                if(request.getSession(false)!=null) request.getSession(false).invalidate();
                SecurityContextHolder.clearContext();
                response.setStatus(401);response.setContentType("application/json");
                response.getWriter().write("{\"error\":\"account_disabled\"}");return;
            }
        }
        chain.doFilter(request,response);
    }
}


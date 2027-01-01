package com.richcomes.garage.inventory.grn.controller;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.*;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.config.annotation.*;

@RestController
public class PurchasingGate implements WebMvcConfigurer {
    private final String pin;
    private record Grant(String ticket, long until) {}
    private record Failures(int count, long until) {}
    private final Map<String,Grant> grants = new HashMap<>();
    private final Map<String,Failures> failures = new HashMap<>();

    public PurchasingGate(@Value("${RICHCOMES_GRN_PIN:}") String pin) {
        this.pin = pin;
    }

    private static String session(HttpServletRequest r) {
        String bearer = r.getHeader("Authorization");
        if (r.getUserPrincipal()==null || bearer==null || bearer.isBlank())
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(bearer.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    @GetMapping("/api/inventory/grns/access")
    public synchronized ResponseEntity<Map<String,String>> unlock(HttpServletRequest r) {
        if (!pin.matches("[0-9]{4,12}")) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        String key=session(r);
        String account=r.getUserPrincipal().getName();
        long now=System.currentTimeMillis();
        failures.values().removeIf(f->f.until()<=now);
        grants.values().removeIf(g->g.until()<=now);
        Failures f=failures.getOrDefault(account,new Failures(0,now+60000));
        if (f.count()>=5) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
        String input=r.getHeader("X-Purchasing-Pin");
        if (input==null || !MessageDigest.isEqual(pin.getBytes(StandardCharsets.UTF_8),
                input.getBytes(StandardCharsets.UTF_8))) {
            failures.put(account,new Failures(f.count()+1,f.until()));
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        failures.remove(account);
        String ticket=UUID.randomUUID().toString();
        grants.put(key,new Grant(ticket,now+Duration.ofMinutes(10).toMillis()));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of("ticket",ticket));
    }

    private synchronized boolean allowed(HttpServletRequest r) {
        Grant g=grants.get(session(r));
        return g!=null && g.until()>System.currentTimeMillis() &&
                g.ticket().equals(r.getHeader("X-Purchasing-Ticket"));
    }

    @Override public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new org.springframework.web.servlet.HandlerInterceptor() {
            @Override public boolean preHandle(HttpServletRequest r, jakarta.servlet.http.HttpServletResponse response,
                    Object handler) {
                if (handler instanceof org.springframework.web.method.HandlerMethod method) {
                    Class<?> type = method.getBeanType();
                    boolean receipt = GRNController.class.isAssignableFrom(type) ||
                        ("getPurchaseHistory".equals(method.getMethod().getName()) &&
                        type.getName().contains(".inventory.supplier."));
                    if (receipt && !allowed(r)) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
                }
                return true;
            }
        }).addPathPatterns("/api/inventory/**");
    }
}

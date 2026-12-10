package com.smartcampus.web;

import com.smartcampus.auth.JwtTokenService;
import org.springframework.stereotype.Component;

@Component
public class JwtAuth {

  private final JwtTokenService jwtTokenService;

  public JwtAuth(JwtTokenService jwtTokenService) {
    this.jwtTokenService = jwtTokenService;
  }

  public JwtTokenService.JwtClaims parseBearer(String authHeader) {
    if (authHeader == null || !authHeader.startsWith("Bearer ")) {
      return null;
    }
    try {
      return jwtTokenService.validate(authHeader.substring("Bearer ".length()).trim());
    } catch (Exception ex) {
      return null;
    }
  }
}
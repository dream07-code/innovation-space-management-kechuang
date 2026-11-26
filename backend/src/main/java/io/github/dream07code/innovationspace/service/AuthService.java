package io.github.dream07code.innovationspace.service;

import io.github.dream07code.innovationspace.security.IdempotencyService;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.security.SessionService;
import io.github.dream07code.innovationspace.common.exception.ApiException;
import java.util.*;

public interface AuthService {
  SessionService.IssuedSession login(String account, String password);
  SessionService.RefreshResult refresh(String token);
  void changePassword(SessionPrincipal principal, String oldPassword, String newPassword);
  java.util.Map<String, Object> identity(long userId);
  java.util.Map<String, Object> me(SessionPrincipal p);
}

package com.eventhub.eventhub_backend.auth.service.Impl;


import com.eventhub.eventhub_backend.auth.dto.request.LoginRequest;
import com.eventhub.eventhub_backend.auth.dto.request.RegisterRequest;
import com.eventhub.eventhub_backend.auth.dto.response.LoginResponse;
import com.eventhub.eventhub_backend.auth.dto.response.RegisterResponse;
import com.eventhub.eventhub_backend.auth.security.JwtService;
import com.eventhub.eventhub_backend.auth.service.AuthService;
import com.eventhub.eventhub_backend.common.exception.AppException;
import com.eventhub.eventhub_backend.common.exception.ErrorCode;
import com.eventhub.eventhub_backend.common.ratelimit.RateLimiterService;
import com.eventhub.eventhub_backend.user.entity.Role;
import com.eventhub.eventhub_backend.user.entity.Status;
import com.eventhub.eventhub_backend.user.entity.User;
import com.eventhub.eventhub_backend.user.mapper.UserMapper;
import com.eventhub.eventhub_backend.user.repository.UserRepository;
import jakarta.transaction.Transactional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Locale;

@Service
public class AuthServiceImpl implements AuthService {


    private final UserRepository userRepository;
    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final RateLimiterService rateLimiter;
    /** So khớp với hash này khi email không tồn tại, để thời gian phản hồi không lộ email nào có tài khoản. */
    private final String unknownUserHash;

    @Value("${eventhub.auth.login.window:PT15M}")
    private Duration loginWindow = Duration.ofMinutes(15);

    @Value("${eventhub.auth.login.max-per-ip:100}")
    private int maxLoginsPerIp = 100;

    @Value("${eventhub.auth.login.max-per-account-and-ip:10}")
    private int maxLoginsPerAccountAndIp = 10;

    @Value("${eventhub.auth.login.max-per-account:50}")
    private int maxLoginsPerAccount = 50;

    public AuthServiceImpl(UserRepository userRepository, UserMapper userMapper, PasswordEncoder passwordEncoder,
                           JwtService jwtService, RateLimiterService rateLimiter) {
        this.userRepository = userRepository;
        this.userMapper = userMapper;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.rateLimiter = rateLimiter;
        this.unknownUserHash = passwordEncoder.encode("unknown-user");
    }

    @Override
    @Transactional
    public RegisterResponse register(RegisterRequest request) {
        if (userRepository.existsByEmail(request.getEmail())) {
            throw new AppException(ErrorCode.USER_EXISTED);

        }

        User user = userMapper.toUser(request);

        user.setPassword(passwordEncoder.encode(request.getPassword()));
        user.setRole(Role.CUSTOMER);
        user.setStatus(Status.ACTIVE);

        userRepository.save(user);
        return userMapper.toRegisterResponse(user);

    }

    @Override
    public LoginResponse login(LoginRequest request, String clientIp) {

        checkLoginRate(request.getEmail(), clientIp);

        User user = userRepository.findByEmail(request.getEmail()).orElse(null);
        boolean passwordMatches = passwordEncoder.matches(
                request.getPassword(),
                user != null ? user.getPassword() : unknownUserHash
        );
        // Một lỗi chung cho cả hai trường hợp: không cho dò email nào có tài khoản.
        if (user == null || !passwordMatches) {
            throw new AppException(ErrorCode.INVALID_CREDENTIALS);
        }

        if (user.getStatus() != Status.ACTIVE) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }

        String accessToken = jwtService.generateToken(user);

        return LoginResponse.builder()
                .accessToken(accessToken)
                .tokenType("Bearer")
                .expiresIn(jwtService.getExpiration())
                .build();
    }

    /**
     * Đếm mọi lần thử, kể cả lần đúng. Hạn mức chung của tài khoản được xét sau cùng: một IP dừng ở hạn mức tài khoản + IP
     * nên không dùng hết hạn mức chung của tài khoản và không khóa được chủ tài khoản đăng nhập từ nơi khác.
     */
    private void checkLoginRate(String email, String clientIp) {
        String account = email.trim().toLowerCase(Locale.ROOT);
        if (!rateLimiter.tryAcquire("login-ip:" + clientIp, maxLoginsPerIp, loginWindow)
                || !rateLimiter.tryAcquire("login-account-ip:" + account + ":" + clientIp, maxLoginsPerAccountAndIp, loginWindow)
                || !rateLimiter.tryAcquire("login-account:" + account, maxLoginsPerAccount, loginWindow)) {
            throw new AppException(ErrorCode.TOO_MANY_REQUESTS);
        }
    }


}

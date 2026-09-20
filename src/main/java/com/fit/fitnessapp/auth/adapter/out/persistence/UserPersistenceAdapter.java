package com.fit.fitnessapp.auth.adapter.out.persistence;

import com.fit.fitnessapp.auth.UserApi;
import com.fit.fitnessapp.auth.adapter.out.persistence.entity.user.Role;
import com.fit.fitnessapp.auth.adapter.out.persistence.entity.user.User;
import com.fit.fitnessapp.auth.adapter.out.persistence.repository.UserRepository;
import com.fit.fitnessapp.auth.application.port.out.UserPersistencePort;
import com.fit.fitnessapp.auth.domain.RegisterRequest;
import com.fit.fitnessapp.exception.UserAlreadyExistsException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.List;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class UserPersistenceAdapter implements UserPersistencePort, UserApi {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Override
    public Long registerUser(RegisterRequest registerRequest){
        String normalizedEmail = registerRequest.email() != null ? registerRequest.email().toLowerCase().trim() : null;

        if(userRepository.existsUserByUsername(registerRequest.username())){
            throw new UserAlreadyExistsException("User with such username already exists");
        }
        if(normalizedEmail != null && userRepository.existsUserByEmail(normalizedEmail)){
            throw new UserAlreadyExistsException("User with such email already exists");
        }

        User user = new User();
        user.setUsername(registerRequest.username());
        user.setPassword(passwordEncoder.encode(registerRequest.password()));
        user.setEmail(normalizedEmail != null ? normalizedEmail : registerRequest.email());
        user.setRoles(Set.of(Role.USER));
        try {
            userRepository.saveAndFlush(user);
            return user.getId();
        } catch (DataIntegrityViolationException exception) {
            throw new UserAlreadyExistsException("User with such username or email already exists");
        }
    }

    @Override
    public List<Long> getAllUserIds() {
        return userRepository.findAll().stream().map(User::getId).toList();
    }
}

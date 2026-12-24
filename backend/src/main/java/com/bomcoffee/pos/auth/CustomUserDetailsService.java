package com.bomcoffee.pos.auth;

import com.bomcoffee.pos.user.entity.User;
import com.bomcoffee.pos.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class CustomUserDetailsService implements UserDetailsService {

    private final UserRepository userRepository;

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException("Không tìm thấy user: " + username));

        return new AccountPrincipal(user);
    }

    static final class AccountPrincipal extends org.springframework.security.core.userdetails.User {
        private final Long accountId;

        AccountPrincipal(User user) {
            super(user.getUsername(), user.getPasswordHash(), user.isActive(), true, true, true,
                    List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole().getName())));
            this.accountId = user.getId();
        }

        Long accountId() {
            return accountId;
        }
    }
}

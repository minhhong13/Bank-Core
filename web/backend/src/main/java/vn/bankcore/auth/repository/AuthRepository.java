package vn.bankcore.auth.repository;

import java.util.Optional;
import java.sql.Connection;
import java.sql.SQLException;
import vn.bankcore.auth.model.AuthUser;
import vn.bankcore.auth.model.TokenState;

public interface AuthRepository {
    Optional<AuthUser> findByUsername(String username);
    Optional<AuthUser> findById(Connection connection, long ndId) throws SQLException;
    Optional<TokenState> findTokenState(Connection connection, long ndId) throws SQLException;
    boolean recordLogin(String username, String outcome, String ipAddress, String device);
}

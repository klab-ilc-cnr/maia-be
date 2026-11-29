package it.cnr.ilc.maia.repository;

import it.cnr.ilc.maia.model.User;
import jakarta.validation.constraints.NotBlank;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.util.Optional;

@Repository
public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByEmail(@NotBlank String email);

    Optional<User> findByUsername(@NotBlank String username);

    @Query("select u.username from User u where u.username = :username")
    Optional<String> findStoredUsername(@Param("username") String username);

    Optional<User> findByUsernameAndPassword(@NotBlank String username, @NotBlank String password);
}

package com.company.project.module.event.repository;

import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface EventResponsibleRepository extends Repository<User, Long> {
    @Query("select u from User u where u.status=:status and (u.id=:ownerId or exists "
            + "(select m.id from ClanMembership m where m.user.id=u.id and m.clan.id=:clanId "
            + "and m.status=com.company.project.module.clan.enums.MembershipStatus.ACTIVE)) order by u.id")
    Page<User> candidates(@Param("clanId") Long clanId, @Param("ownerId") Long ownerId,
            @Param("status") UserStatus status, Pageable pageable);

    @Query("select u from User u where u.id=:userId and u.status=:status and (u.id=:ownerId or exists "
            + "(select m.id from ClanMembership m where m.user.id=u.id and m.clan.id=:clanId "
            + "and m.status=com.company.project.module.clan.enums.MembershipStatus.ACTIVE))")
    Optional<User> assignable(@Param("clanId") Long clanId, @Param("ownerId") Long ownerId,
            @Param("status") UserStatus status, @Param("userId") Long userId);
}

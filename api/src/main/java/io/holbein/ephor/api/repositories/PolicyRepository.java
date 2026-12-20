package io.holbein.ephor.api.repositories;

import io.holbein.ephor.api.entity.Policy;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PolicyRepository extends JpaRepository<Policy, Long>, PolicyRepositoryCustom {

    List<Policy> findAllByOrderByIdAsc();
}

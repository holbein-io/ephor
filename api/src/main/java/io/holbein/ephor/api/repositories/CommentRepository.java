package io.holbein.ephor.api.repositories;

import io.holbein.ephor.api.entity.Comment;
import io.holbein.ephor.api.model.enums.EntityType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface CommentRepository extends JpaRepository<Comment, Long> {

    List<Comment> findByEntityTypeAndEntityIdOrderByCreatedAtDesc(EntityType entityType, Long entityId);

    Optional<Comment> findByIdAndEntityTypeAndEntityId(Long id, EntityType entityType, Long entityId);

    List<Comment> findByEntityTypeAndEntityIdOrderByCreatedAtAsc(EntityType entityType, Long entityId);

    List<Comment> findByCreatedByOrderByCreatedAtDesc(String createdBy);
}

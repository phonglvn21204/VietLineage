package com.company.project.module.familytree.repository;

import com.company.project.module.familytree.entity.TreePresentation;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface TreePresentationRepository extends JpaRepository<TreePresentation, Long> {
    Optional<TreePresentation> findByTreeIdAndViewKey(Long treeId, String viewKey);
    long countByTreeIdAndViewKeyStartingWith(Long treeId, String prefix);
}

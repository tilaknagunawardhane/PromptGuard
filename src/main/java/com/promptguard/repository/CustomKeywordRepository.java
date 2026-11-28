package com.promptguard.repository;

import com.promptguard.entity.CustomKeyword;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/** Database access for {@link CustomKeyword}. */
@Repository
public interface CustomKeywordRepository extends JpaRepository<CustomKeyword, Long> {

    boolean existsByKeywordIgnoreCase(String keyword);

    List<CustomKeyword> findAllByOrderByKeywordAsc();
}

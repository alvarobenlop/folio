package es.folio.cases;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CaseRepository extends JpaRepository<LegalCase, UUID> {}

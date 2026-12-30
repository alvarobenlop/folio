package es.folio.agenda;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DeadlineRepository extends JpaRepository<Deadline, UUID> {}

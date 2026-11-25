package demo.brokenapp;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// Fault A: pool exhaustion. The transaction takes a pooled connection on the
// first query and keeps it for the whole 5 second sleep.
@Service
public class CheckoutService {

	private final JdbcTemplate jdbc;

	public CheckoutService(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@Transactional
	public String checkout() throws InterruptedException {
		jdbc.queryForObject("SELECT 1", Integer.class);
		Thread.sleep(5000);
		return "checkout ok";
	}
}

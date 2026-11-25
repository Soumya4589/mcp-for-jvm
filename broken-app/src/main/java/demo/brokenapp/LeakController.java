package demo.brokenapp;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

// Fault B: memory leak. Every call keeps 1 MB alive in a static list.
@RestController
public class LeakController {

	private static final List<byte[]> LEAK = Collections.synchronizedList(new ArrayList<>());

	@GetMapping("/leak")
	public String leak() {
		LEAK.add(new byte[1_000_000]);
		return "leaked " + LEAK.size() + " MB";
	}

	@GetMapping("/leak/reset")
	public String reset() {
		LEAK.clear();
		return "leak cleared";
	}
}

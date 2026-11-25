package demo.brokenapp;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class CheckoutController {

	private final CheckoutService checkoutService;

	public CheckoutController(CheckoutService checkoutService) {
		this.checkoutService = checkoutService;
	}

	@GetMapping("/checkout")
	public String checkout() throws InterruptedException {
		return checkoutService.checkout();
	}
}

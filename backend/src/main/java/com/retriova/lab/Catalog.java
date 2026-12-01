package com.retriova.lab;

import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static com.retriova.lab.ApiModels.*;

@Service
class Catalog {
    private final List<Product> products = List.of(
            new Product("SIGNAL", "Signal Keyboard", "Low-profile mechanical keyboard", 8900),
            new Product("ORBIT", "Orbit Mouse", "Wireless precision mouse", 5400),
            new Product("RELAY", "Relay Hub", "Seven-port USB-C desktop hub", 6900));

    List<Product> products() { return products; }

    Product require(String sku) {
        return products.stream().filter(product -> product.sku().equals(sku)).findFirst()
                .orElseThrow(() -> new ResponseStatusException(BAD_REQUEST, "Unknown sample product"));
    }
}

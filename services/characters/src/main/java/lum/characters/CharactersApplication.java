package lum.characters;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication(scanBasePackages = "lum")
public class CharactersApplication {
    public static void main(String[] args) {
        SpringApplication.run(CharactersApplication.class, args);
    }
}

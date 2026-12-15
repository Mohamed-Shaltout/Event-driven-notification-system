package app;

import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Connection;
import com.rabbitmq.client.ConnectionFactory;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

public class UserServiceApplication {

    public static void main(String[] args) throws Exception {

        ConnectionFactory factory = new ConnectionFactory();
        String rabbitHost = System.getenv().getOrDefault("RABBITMQ_HOST", "localhost");
        factory.setHost(rabbitHost);

        Connection connection = factory.newConnection();
        Channel channel = connection.createChannel();

        channel.exchangeDeclare("events", "direct", true);

        HttpServer server = HttpServer.create(new InetSocketAddress(8080), 0);

        server.createContext("/signup", exchange -> {
            try {
                if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                    exchange.sendResponseHeaders(405, -1);
                    exchange.close();
                    return;
                }

                InputStream input = exchange.getRequestBody();
                String body = new String(input.readAllBytes(), StandardCharsets.UTF_8);

                String message = "{\"type\":\"user.created\"," + body.substring(1, body.length() - 1) + "}";
                channel.basicPublish("events", "user.created", null, message.getBytes(StandardCharsets.UTF_8));

                System.out.println("Published: " + message);
                exchange.sendResponseHeaders(201, -1);
                exchange.close();

            } catch (Exception e) {
                System.out.println("Request failed: " + e.getMessage());
                exchange.sendResponseHeaders(500, -1);
                exchange.close();
            }
        });

        server.start();
        System.out.println("User service listening on http://localhost:8080/signup");

        while (true) {
            Thread.sleep(1000);
        }
    }
}
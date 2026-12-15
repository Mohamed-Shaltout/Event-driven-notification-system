package app;

import com.rabbitmq.client.Connection;
import com.rabbitmq.client.ConnectionFactory;
import com.rabbitmq.client.Channel;
import java.nio.charset.StandardCharsets;

public class UserServiceApplication {
    public static void main(String[] args) throws Exception {
        String message = "{\"type\":\"user.created\",\"userId\":1,\"email\":\"mohamed@example.com\"}";
        ConnectionFactory factory =new ConnectionFactory();
        factory.setHost("localhost");
        try(Connection connection = factory.newConnection(); 
            Channel channel = connection.createChannel();){
            
            channel.exchangeDeclare("events" , "direct" , true);
            channel.basicPublish("events", "user.created", null, message.getBytes(StandardCharsets.UTF_8));
            System.out.println("published: " + message);
        }
        System.out.println("Connection ended");
    }
}

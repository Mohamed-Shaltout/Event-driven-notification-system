package app;

import com.rabbitmq.client.Connection;
import com.rabbitmq.client.ConnectionFactory;
import com.rabbitmq.client.Channel;
import com.rabbitmq.client.DeliverCallback;
import java.nio.charset.StandardCharsets;

public class NotificationServiceApplication {
    public static void main(String[] args) throws Exception {
        ConnectionFactory factory =new ConnectionFactory();
        String rabbitHost = System.getenv().getOrDefault("RABBITMQ_HOST", "localhost");
        factory.setHost(rabbitHost);
        try(Connection connection = factory.newConnection(); 
            Channel channel = connection.createChannel();){
            
            channel.queueDeclare("notifications" , true , false , false , null);
            channel.queueBind("notifications" ,"events", "user.created");
            DeliverCallback deliverCallback = (consumerTag , delivery) -> {
                String message = new String(delivery.getBody() , StandardCharsets.UTF_8);
                System.out.println("Notification: " + message);
                long tag = delivery.getEnvelope().getDeliveryTag();
                channel.basicAck(tag, false);
                System.out.println("Acked tag: " + tag);
            };
            channel.basicConsume("notifications" , false ,deliverCallback , consumerTag -> {});
            System.out.println("Waiting for notifications");
            while (true) {
                Thread.sleep(1000);
            }
        }
    }
}

import config.ApplicationConfig;
import model.Customer;
import model.Dish;
import model.Order;
import repository.OrderRepository;
import service.OrderService;

import java.util.List;

public class ConfigDemo {
    public static void main(String[] args) {
        ApplicationConfig config;
        try {
            config = ApplicationConfig.load();
        } catch (IllegalArgumentException e) {
            System.err.println("Ошибка конфигурации: " + e.getMessage());
            System.exit(1);
            return;
        }

        System.out.printf("Конфигурация: env=%s, minOrder=%.2f, delivery=%.2f, discount=%.1f%%, secretSet=%s%n",
                config.getEnvironment(), config.getMinOrderAmount(),
                config.getDeliveryCost(), config.getAdminPromoDiscount(), config.hasAdminPromoSecret());

        OrderService orderService = new OrderService(new OrderRepository(), config);
        Customer customer = new Customer(1, "Иванов", "Иван", "Иванович", "123", 2000.0);
        Dish salad = new Dish(1, "Салат", new String[]{}, 200.0);
        Dish steak = new Dish(2, "Стейк", new String[]{}, 500.0);
        Dish shrimp = new Dish(3, "Креветка", new String[]{}, 50.0);

        Order saladOrder = tryOrder(orderService, customer, salad, "1) Салат 200.0");
        Order steakOrder = tryOrder(orderService, customer, steak, "2) Стейк 500.0");
        Order shrimpOrder = tryOrder(orderService, customer, shrimp, "3) Креветка 50.0");

        verifySmokeResults(config, salad, saladOrder, steak, steakOrder, shrimpOrder);

        if (steakOrder != null) {
            tryPromo(orderService, steakOrder, customer, "wrong-key");
            tryPromo(orderService, steakOrder, customer, config.getAdminPromoSecret());
        }

        System.out.printf("SMOKE TEST PASSED [env=%s, minOrder=%.2f, delivery=%.2f]%n",
                config.getEnvironment(), config.getMinOrderAmount(), config.getDeliveryCost());
    }

    private static void verifySmokeResults(
            ApplicationConfig config,
            Dish salad,
            Order saladOrder,
            Dish steak,
            Order steakOrder,
            Order shrimpOrder) {
        String expectedEnv = System.getProperty("smoke.expected.env");
        if (expectedEnv != null && !expectedEnv.isBlank()
                && !config.getEnvironment().equalsIgnoreCase(expectedEnv.trim())) {
            failSmoke("Ожидалось окружение '" + expectedEnv.trim()
                    + "', но загружено '" + config.getEnvironment() + "'");
        }
        System.out.printf("!!!!!!!! Выполнение smoke-теста... !!!!!!!!");
        if (steakOrder == null) {
            failSmoke("Заказ на стейк (500.0) должен быть успешно оформлен");
        }
        if (Math.abs(steakOrder.dishesPrice - steak.price) > 0.001) {
            failSmoke("Неверная стоимость блюд для стейка: " + steakOrder.dishesPrice);
        }
        if (Math.abs(steakOrder.deliveryCost - config.getDeliveryCost()) > 0.001) {
            failSmoke("Неверная стоимость доставки: ожидалось " + config.getDeliveryCost()
                    + ", получено " + steakOrder.deliveryCost);
        }
        double expectedSteakTotal = steak.price + config.getDeliveryCost();
        if (Math.abs(steakOrder.price - expectedSteakTotal) > 0.001) {
            failSmoke("Неверная итоговая сумма для стейка: ожидалось " + expectedSteakTotal
                    + ", получено " + steakOrder.price);
        }

        if (shrimpOrder != null) {
            failSmoke("Заказ на креветку (50.0) должен быть отклонен из-за минимальной суммы заказа");
        }

        if (salad.price >= config.getMinOrderAmount()) {
            if (saladOrder == null) {
                failSmoke("Заказ на салат (200.0) должен быть оформлен при minOrder="
                        + config.getMinOrderAmount());
            }
            double expectedSaladTotal = salad.price + config.getDeliveryCost();
            if (Math.abs(saladOrder.price - expectedSaladTotal) > 0.001) {
                failSmoke("Неверная итоговая сумма для салата: ожидалось " + expectedSaladTotal
                        + ", получено " + saladOrder.price);
            }
        } else {
            if (saladOrder != null) {
                failSmoke("Заказ на салат (200.0) должен быть отклонен при minOrder="
                        + config.getMinOrderAmount());
            }
        }
    }

    private static void failSmoke(String reason) {
        System.err.println("SMOKE TEST FAILED: " + reason);
        System.exit(1);
    }

    private static Order tryOrder(OrderService service, Customer customer, Dish dish, String label) {
        try {
            Order order = service.createOrder(customer, List.of(dish));
            System.out.printf("%s -> оформлен №%d (блюда=%.2f, доставка=%.2f, итого=%.2f)%n",
                    label, order.id, order.dishesPrice, order.deliveryCost, order.price);
            return order;
        } catch (IllegalArgumentException e) {
            System.out.println(label + " -> отказ: " + e.getMessage());
            return null;
        }
    }

    private static void tryPromo(OrderService service, Order order, Customer customer, String secret) {
        try {
            double before = order.price;
            service.applyAdminPromoCode(order, customer, "ADMIN-VIP", secret);
            System.out.printf("4) Промокод '%s' применен: до=%.2f, после=%.2f%n",
                    order.promoCode, before, order.price);
        } catch (SecurityException e) {
            System.out.println("4) Промокод отклонен: " + e.getMessage());
        }
    }
}

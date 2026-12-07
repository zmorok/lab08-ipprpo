package service;

import config.ApplicationConfig;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import model.Customer;
import model.Dish;
import model.Order;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import repository.IRepository;

import java.util.List;
import java.util.Objects;

public class OrderService {
    private static final Logger logger = LoggerFactory.getLogger(OrderService.class);

    private final IRepository<Order> repository;
    private final ApplicationConfig config;

    private final Counter totalOperationsCounter;
    private final Counter successOperationsCounter;
    private final Counter errorOperationsCounter;
    private final Counter dishesOrderedCounter;
    private final Counter revenueCounter;

    public OrderService(IRepository<Order> repository, ApplicationConfig config) {
        this(repository, config, new SimpleMeterRegistry());
    }

    public OrderService(IRepository<Order> repository, ApplicationConfig config, MeterRegistry meterRegistry) {
        this.repository = Objects.requireNonNull(repository, "repository не может быть null");
        this.config = Objects.requireNonNull(config, "config не может быть null");
        Objects.requireNonNull(meterRegistry, "meterRegistry не может быть null");

        this.totalOperationsCounter = Counter.builder("application_operations_total")
                .description("Общее количество попыток оформления заказа")
                .register(meterRegistry);

        this.successOperationsCounter = Counter.builder("application_operations_success_total")
                .description("Количество успешно оформленых заказов")
                .register(meterRegistry);

        this.errorOperationsCounter = Counter.builder("application_operations_error_total")
                .description("Количество ошибок при оформлении заказов")
                .register(meterRegistry);

        this.dishesOrderedCounter = Counter.builder("food_delivery_dishes_ordered_total")
                .description("Общее количество заказанных блюд в системе доставки еды")
                .register(meterRegistry);

        this.revenueCounter = Counter.builder("food_delivery_revenue_total")
                .description("Общая выручка от успешно оформленных заказов доставки еды")
                .register(meterRegistry);
    }

    public Order createOrder(Customer customer, List<Dish> dishes) {
        totalOperationsCounter.increment();

        if (customer == null || dishes == null || dishes.isEmpty()) {
            errorOperationsCounter.increment();
            throw new IllegalArgumentException("Данные заказа заполнены неверно");
        }

        double dishesPrice = 0;
        for (Dish dish : dishes) {
            dishesPrice += dish.price;
        }

        double minOrderAmount = config.getMinOrderAmount();
        if (dishesPrice < minOrderAmount) {
            errorOperationsCounter.increment();
            logger.warn(
                    "Отказ оформления заказа в окружении {}: сумма блюд ({}) меньше минимальной суммы заказа ({}).",
                    config.getEnvironment(),
                    dishesPrice,
                    minOrderAmount);
            throw new IllegalArgumentException(
                    String.format(
                            "Сумма блюд (%.2f) меньше допустимой минимальной суммы (%.2f)",
                            dishesPrice,
                            minOrderAmount)
            );
        }

        double deliveryCost = config.getDeliveryCost();
        double totalPrice = dishesPrice + deliveryCost;

        if (customer.cash < totalPrice) {
            errorOperationsCounter.increment();
            logger.warn(
                    "Недостаточно средств у клиента {}. Баланс: {}, итоговая сумма (блюда + доставка): {}",
                    customer.id,
                    customer.cash,
                    totalPrice);
            throw new IllegalArgumentException(
                    String.format(
                            "Не хватает средств (%.2f) для оплаты заказа на итоговую сумму %.2f (блюда %.2f + доставка %.2f)",
                            customer.cash,
                            totalPrice,
                            dishesPrice,
                            deliveryCost)
            );
        }

        customer.cash -= totalPrice;
        int id = repository.getMaxId() + 1;
        Order order = new Order(id, customer.id, dishes, deliveryCost);

        try {
            repository.add(order);
        } catch (RuntimeException e) {
            errorOperationsCounter.increment();
            logger.error("Ошибка сохранения заказа клиента {}", customer.id, e);
            throw e;
        }

        successOperationsCounter.increment();
        dishesOrderedCounter.increment(dishes.size());
        revenueCounter.increment(totalPrice);
        logger.info(
                "Заказ №{} успешно оформлен [env={}]. Клиент: {}, блюда: {}, доставка: {}, итого: {}",
                order.id,
                config.getEnvironment(),
                customer.id,
                order.dishesPrice,
                order.deliveryCost,
                order.price);

        return order;
    }

    public Order applyAdminPromoCode(Order order, Customer customer, String promoCode, String providedSecret) {
        if (order == null || customer == null || promoCode == null || promoCode.isBlank()) {
            throw new IllegalArgumentException("Параметры применения административного промокода заполнены неверно");
        }
        if (order.promoApplied) {
            throw new IllegalStateException("Промокод уже применен к заказу №" + order.id);
        }
        if (!config.hasAdminPromoSecret()) {
            logger.warn("Отказано в применении административного промокода к заказу №{}: секрет не задан", order.id);
            throw new SecurityException("Административный секрет не настроен в окружении");
        }
        if (!config.isValidAdminSecret(providedSecret)) {
            logger.warn("Отказано в применении административного промокода к заказу №{}: передан неверный секрет", order.id);
            throw new SecurityException("Отказано: неверный секрет для административного промокода");
        }

        double discountPercent = config.getAdminPromoDiscount();
        double discountAmount = order.price * (discountPercent / 100.0);
        order.price -= discountAmount;
        customer.cash += discountAmount;
        order.promoApplied = true;
        order.promoCode = promoCode.trim();

        logger.info(
                "Административный промокод '{}' ({}%) применен к заказу №{}. Итоговая стоимость: {}",
                order.promoCode,
                discountPercent,
                order.id,
                order.price);

        return order;
    }

    public ApplicationConfig getConfig() {
        return config;
    }

    public String testMethod() {
        StringBuilder sb = new StringBuilder("String var2 =");

        for (int i = 1; i < 5; i++) {
            sb.append(" ").append(i);
        }

        return sb.toString();
    }

    private void invokeBuild() {
        return;
    }
}

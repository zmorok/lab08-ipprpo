package tests;

import config.ApplicationConfig;
import model.Customer;
import model.Dish;
import model.Order;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import repository.IRepository;
import repository.OrderRepository;
import service.OrderService;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class OrderServiceTest {

    private IRepository<Order> repo;
    private ApplicationConfig testConfig;
    private OrderService service;

    @BeforeEach
    void setUp() {
        repo = new OrderRepository();
        testConfig = new ApplicationConfig("test", 300.0, 150.0, 20.0, "test-admin-secret");
        service = new OrderService(repo, testConfig);
    }

    @Test
    void createOrder_Positive_IncludesDeliveryCost() {
        Customer customer = new Customer(1, "Иванов", "Иван", "Иванович", "123", 1000.0);
        Dish dish = new Dish(1, "Стейк", new String[]{}, 500.0);

        Order createdOrder = service.createOrder(customer, List.of(dish));

        assertNotNull(createdOrder);
        assertEquals(500.0, createdOrder.dishesPrice, 0.001);
        assertEquals(150.0, createdOrder.deliveryCost, 0.001);
        assertEquals(650.0, createdOrder.price, 0.001);
        assertEquals(350.0, customer.cash, 0.001);
        assertEquals(1, repo.getAll().size());
    }

    @Test
    void createOrder_Negative_NotEnoughCashForTotalWithDelivery() {
        Customer customer = new Customer(1, "Иванов", "Иван", "Иванович", "123", 550.0);
        Dish dish = new Dish(1, "Стейк", new String[]{}, 500.0);

        assertThrows(IllegalArgumentException.class, () -> {
            service.createOrder(customer, List.of(dish));
        });

        assertEquals(550.0, customer.cash, 0.001);
        assertEquals(0, repo.getAll().size());
    }

    @Test
    void createOrder_Negative_BelowMinOrderPrice() {
        Customer customer = new Customer(1, "Иванов", "Иван", "Иванович", "123", 1000.0);
        Dish cheapDish = new Dish(1, "Чай", new String[]{}, 100.0);

        assertThrows(IllegalArgumentException.class, () -> {
            service.createOrder(customer, List.of(cheapDish));
        });

        assertEquals(1000.0, customer.cash, 0.001);
        assertEquals(0, repo.getAll().size());
    }

    @Test
    void createOrder_WithSeveralDishes() {
        Customer customer = new Customer(1, "Иванов", "Иван", "Иванович", "123", 1000.0);

        Dish steak = new Dish(1, "Стейк", new String[]{}, 500.0);
        Dish salad = new Dish(2, "Салат", new String[]{}, 200.0);
        List<Dish> dishes = List.of(steak, salad);

        Order order = service.createOrder(customer, dishes);

        assertEquals(700.0, order.dishesPrice, 0.001);
        assertEquals(150.0, order.deliveryCost, 0.001);
        assertEquals(850.0, order.price, 0.001);
        assertEquals(150.0, customer.cash, 0.001);
        assertEquals(customer.id, order.idCustomer);
        assertIterableEquals(dishes, order.orderedDishes);
        assertEquals(1, repo.getAll().size());
        assertSame(order, repo.getById(order.id));
    }

    @Test
    void createOrder_DifferentBehaviorInDevAndTestConfigs() {
        ApplicationConfig devConfig = new ApplicationConfig("dev", 100.0, 50.0, 10.0, "dev-secret");
        OrderService devService = new OrderService(new OrderRepository(), devConfig);

        Dish salad = new Dish(1, "Салат", new String[]{}, 200.0);
        Customer devCustomer = new Customer(1, "Иванов", "Иван", "Иванович", "123", 1000.0);
        Customer testCustomer = new Customer(2, "Петров", "Петр", "Петрович", "456", 1000.0);

        Order devOrder = devService.createOrder(devCustomer, List.of(salad));
        assertEquals(250.0, devOrder.price, 0.001);
        assertEquals(750.0, devCustomer.cash, 0.001);

        assertThrows(IllegalArgumentException.class, () -> {
            service.createOrder(testCustomer, List.of(salad));
        });
        assertEquals(1000.0, testCustomer.cash, 0.001);
    }

    @Test
    void applyAdminPromoCode_Positive() {
        Customer customer = new Customer(1, "Иванов", "Иван", "Иванович", "123", 1000.0);
        Dish steak = new Dish(1, "Стейк", new String[]{}, 500.0);
        Order order = service.createOrder(customer, List.of(steak));

        Order discounted = service.applyAdminPromoCode(order, customer, "ADMIN-20", "test-admin-secret");

        assertTrue(discounted.promoApplied);
        assertEquals("ADMIN-20", discounted.promoCode);
        assertEquals(520.0, discounted.price, 0.001);
        assertEquals(480.0, customer.cash, 0.001);
    }

    @Test
    void applyAdminPromoCode_WrongSecret_ThrowsSecurityException() {
        Customer customer = new Customer(1, "Иванов", "Иван", "Иванович", "123", 1000.0);
        Dish steak = new Dish(1, "Стейк", new String[]{}, 500.0);
        Order order = service.createOrder(customer, List.of(steak));

        assertThrows(SecurityException.class, () -> {
            service.applyAdminPromoCode(order, customer, "ADMIN-20", "wrong-secret");
        });

        assertFalse(order.promoApplied);
        assertEquals(650.0, order.price, 0.001);
    }

    @Test
    void applyAdminPromoCode_MissingConfiguredSecret_ThrowsSecurityException() {
        ApplicationConfig noSecretConfig = new ApplicationConfig("dev", 100.0, 50.0, 10.0, null);
        OrderService noSecretService = new OrderService(new OrderRepository(), noSecretConfig);
        Customer customer = new Customer(1, "Иванов", "Иван", "Иванович", "123", 1000.0);
        Dish steak = new Dish(1, "Стейк", new String[]{}, 500.0);
        Order order = noSecretService.createOrder(customer, List.of(steak));

        assertThrows(SecurityException.class, () -> {
            noSecretService.applyAdminPromoCode(order, customer, "ADMIN-10", "any-secret");
        });
    }

    @Test
    void applyAdminPromoCode_AppliedTwice_ThrowsIllegalStateException() {
        Customer customer = new Customer(1, "Иванов", "Иван", "Иванович", "123", 1000.0);
        Dish steak = new Dish(1, "Стейк", new String[]{}, 500.0);
        Order order = service.createOrder(customer, List.of(steak));

        service.applyAdminPromoCode(order, customer, "ADMIN-20", "test-admin-secret");

        assertThrows(IllegalStateException.class, () -> {
            service.applyAdminPromoCode(order, customer, "ADMIN-20", "test-admin-secret");
        });
    }

    @Test
    void createOrder_RepositoryError() {
        IRepository<Order> brokenRepository = new OrderRepository() {
            @Override
            public void add(Order order) {
                throw new RuntimeException("Ошибка базы данных");
            }
        };

        OrderService brokenService = new OrderService(brokenRepository, testConfig);
        Customer customer = new Customer(1, "Иванов", "Иван", "Иванович", "123", 1000.0);
        Dish dish = new Dish(1, "Стейк", new String[]{}, 500.0);

        assertThrows(RuntimeException.class, () -> {
            brokenService.createOrder(customer, List.of(dish));
        });
    }
}

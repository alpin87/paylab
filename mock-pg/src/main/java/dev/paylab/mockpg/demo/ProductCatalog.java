package dev.paylab.mockpg.demo;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.stereotype.Component;

// 데모 상점의 상품과 재고. 가맹점 쪽 상태라 PG 패키지가 아니라 demo 에 둔다.
//
// 재고 차감은 결제 전에 일어난다(실제 상점의 예약과 같다). 결제가 실패하거나
// 사용자가 취소하면 되돌린다 — 안 되돌리면 팔리지도 않은 재고가 영원히 묶인다.
@Component
public class ProductCatalog {

    private static final int DEFAULT_STOCK = 10;

    private final Map<String, Product> products = new LinkedHashMap<>();
    private final Map<String, AtomicInteger> stocks = new ConcurrentHashMap<>();

    public ProductCatalog() {
        add(new Product("keyboard", "기계식 키보드", 29900, "⌨️", "적축 · 무선 · RGB"), DEFAULT_STOCK);
        add(new Product("mouse", "무선 마우스", 19900, "🖱️", "저소음 · 6버튼"), DEFAULT_STOCK);
        add(new Product("monitor", "27인치 모니터", 249000, "🖥️", "QHD · 165Hz"), 3);
    }

    private void add(Product product, int stock) {
        products.put(product.id(), product);
        stocks.put(product.id(), new AtomicInteger(stock));
    }

    public List<Product> all() {
        return List.copyOf(products.values());
    }

    public Optional<Product> find(String productId) {
        return Optional.ofNullable(products.get(productId));
    }

    public int stockOf(String productId) {
        AtomicInteger stock = stocks.get(productId);
        return stock == null ? 0 : stock.get();
    }

    // 재고를 실제로 줄이는 유일한 지점. 남은 수량보다 많이 팔리지 않는다는 성질이
    // 여기 한 곳에 걸려 있으므로 CAS 로 원자적으로 처리한다.
    public boolean reserve(String productId, int quantity) {
        AtomicInteger stock = stocks.get(productId);
        if (stock == null || quantity <= 0) {
            return false;
        }
        while (true) {
            int current = stock.get();
            if (current < quantity) {
                return false;
            }
            if (stock.compareAndSet(current, current - quantity)) {
                return true;
            }
            // 다른 스레드가 먼저 바꿨다 — 다시 읽고 재시도한다
        }
    }

    public void release(String productId, int quantity) {
        AtomicInteger stock = stocks.get(productId);
        if (stock != null && quantity > 0) {
            stock.addAndGet(quantity);
        }
    }

    // 테스트가 재고를 원하는 값으로 맞출 수 있어야 부하 시나리오를 만들 수 있다
    public void resetStock(String productId, int quantity) {
        stocks.computeIfAbsent(productId, key -> new AtomicInteger()).set(quantity);
    }
}

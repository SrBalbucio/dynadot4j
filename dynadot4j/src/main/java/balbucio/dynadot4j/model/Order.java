package balbucio.dynadot4j.model;

import com.google.gson.annotations.SerializedName;
import lombok.*;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Representa um pedido (order) retornado pela API de Orders da Dynadot.
 */
@Getter
@ToString
public class Order {

    @SerializedName("order_id")
    private int orderId;
    @SerializedName(value = "submitted_date", alternate = {"submitted_time"})
    private long submittedDate;
    private String currency;
    @SerializedName("total_cost")
    private String totalCost;
    @SerializedName("total_paid")
    private String totalPaid;
    @SerializedName("payment_method")
    private String paymentMethod;
    /** {@code status} no histórico; {@code order_status} no contrato do {@code order_get_status}. */
    @SerializedName(value = "status", alternate = {"order_status"})
    private String status;
    @SerializedName(value = "order_item_list", alternate = {"order_item", "order_status_item_list"})
    private List<OrderItem> orderItemList;

    public Date getSubmittedDate() {
        return submittedDate > 0 ? new Date(submittedDate) : null;
    }

    public List<OrderItem> getOrderItems() {
        return orderItemList != null ? orderItemList : new ArrayList<>();
    }

    @Getter
    @Setter
    @AllArgsConstructor
    @NoArgsConstructor
    @ToString
    public static class OrderItem {
        private String type;
        private String name;
        private String duration;
        private String cost;
        private String status;
    }
}
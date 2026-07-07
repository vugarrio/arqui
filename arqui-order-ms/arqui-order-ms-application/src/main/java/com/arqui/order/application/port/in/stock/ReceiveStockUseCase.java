package com.arqui.order.application.port.in.stock;

import com.arqui.order.application.stock.command.ReceiveStockCommand;
import com.arqui.order.domain.stock.StockItem;

/**
 * UC-10: entrada de mercancía (gestor). Sin esto ningún producto físico es comprable
 * (A-9: el stock nace a 0). Deja movimiento auditado (I-11).
 */
public interface ReceiveStockUseCase {

    StockItem execute(ReceiveStockCommand command);
}

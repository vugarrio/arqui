package com.arqui.order.application.port.in.promotion;

import com.arqui.order.application.promotion.command.CreateCouponCommand;
import com.arqui.order.application.promotion.result.CouponSummary;

/** UC-13: crear cupón (gestor). Los cupones no se editan (F4-A7): crear + desactivar. */
public interface CreateCouponUseCase {

    CouponSummary execute(CreateCouponCommand command);
}

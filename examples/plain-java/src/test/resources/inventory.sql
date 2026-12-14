CREATE PACKAGE stock AS
    PROCEDURE adjust(p_status OUT VARCHAR2, p_quantity IN OUT NUMBER, p_product_id IN NUMBER);
END stock;
/
CREATE PACKAGE BODY stock AS
    PROCEDURE adjust(p_status OUT VARCHAR2, p_quantity IN OUT NUMBER, p_product_id IN NUMBER) IS
    BEGIN
        IF p_product_id IS NULL THEN
            RAISE_APPLICATION_ERROR(-20001, 'Missing product identifier');
        END IF;
        p_status := CASE WHEN p_quantity IS NULL THEN 'INITIALIZED' ELSE 'ADJUSTED' END;
        p_quantity := COALESCE(p_quantity, 0) + 9;
    END adjust;
END stock;
/
CREATE PROCEDURE check_inventory AS
BEGIN
    NULL;
END;
/
CREATE PROCEDURE copy_item(
    p_label IN OUT VARCHAR2,
    p_price IN OUT NUMBER,
    p_count IN OUT NUMBER,
    p_id IN OUT NUMBER,
    p_weight IN OUT NUMBER,
    p_received IN OUT DATE,
    p_packed IN OUT TIMESTAMP,
    p_scanned IN OUT TIMESTAMP,
    p_tag IN OUT RAW
) AS
BEGIN
    NULL;
END;
/

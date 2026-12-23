-- Dữ liệu có sẵn cho cửa hàng: danh mục, sản phẩm và tồn kho linh kiện máy tính.
-- Flyway chỉ chạy file này một lần cho mỗi database, nên sản phẩm admin đã sửa/lưu trữ về sau không bị nạp lại.
-- An toàn với database đã có dữ liệu: danh mục trùng tên thì dùng lại, sản phẩm trùng SKU hoặc trùng tên thì bỏ qua.
-- Giá (VND) là giá tham khảo tháng 12/2026, admin chỉnh lại được qua API cập nhật sản phẩm.

-- =====================================================
-- 1. DANH MỤC
-- =====================================================

-- name_normalized ghi sẵn vì LOWER() không đổi được chữ có dấu (vd "Ổ") trên database dùng locale C.
INSERT INTO categories (id, name, name_normalized, description)
SELECT gen_random_uuid(), s.name, s.name_normalized, s.description
FROM (VALUES
    ('CPU', 'cpu', 'Bộ vi xử lý Intel và AMD cho máy tính để bàn'),
    ('Mainboard', 'mainboard', 'Bo mạch chủ socket LGA1700, LGA1851, AM4 và AM5'),
    ('RAM', 'ram', 'Bộ nhớ trong DDR4 và DDR5 cho máy tính để bàn'),
    ('Card màn hình', 'card màn hình', 'Card đồ họa rời NVIDIA GeForce và AMD Radeon'),
    ('Ổ cứng SSD', 'ổ cứng ssd', 'Ổ cứng thể rắn M.2 NVMe'),
    ('Ổ cứng HDD', 'ổ cứng hdd', 'Ổ cứng cơ 3.5 inch dung lượng lớn'),
    ('Nguồn máy tính', 'nguồn máy tính', 'Bộ nguồn đạt chuẩn 80 Plus'),
    ('Vỏ máy tính', 'vỏ máy tính', 'Vỏ case Mid Tower và Micro ATX'),
    ('Tản nhiệt CPU', 'tản nhiệt cpu', 'Tản nhiệt khí và tản nhiệt nước AIO'),
    ('Quạt tản nhiệt', 'quạt tản nhiệt', 'Quạt làm mát cho vỏ máy tính')
) AS s (name, name_normalized, description)
WHERE NOT EXISTS (
    SELECT 1 FROM categories c WHERE c.name_normalized = s.name_normalized
);

-- =====================================================
-- 2. DANH SÁCH SẢN PHẨM (bảng tạm, xoá ở cuối file)
-- =====================================================

CREATE TABLE seed_products (
    category VARCHAR(120) NOT NULL,
    position INTEGER NOT NULL,          -- thứ tự trong danh mục
    sku VARCHAR(64) PRIMARY KEY,
    name VARCHAR(200) NOT NULL,
    price NUMERIC(15, 2) NOT NULL,
    original_price NUMERIC(15, 2),
    quantity INTEGER NOT NULL,
    description TEXT NOT NULL,
    id UUID NOT NULL DEFAULT gen_random_uuid()
);

INSERT INTO seed_products (category, position, sku, name, price, original_price, quantity, description) VALUES
-- CPU
('cpu', 1, 'CPU-AMD-R7-7800X3D', 'CPU AMD Ryzen 7 7800X3D', 11990000, 12990000, 15, '8 nhân 16 luồng, xung tối đa 5.0 GHz, 96 MB cache L3 3D V-Cache, socket AM5, TDP 120W. Lựa chọn hàng đầu cho chơi game.'),
('cpu', 2, 'CPU-INTEL-I5-14400F', 'CPU Intel Core i5-14400F', 4490000, 5890000, 40, '10 nhân 16 luồng, xung tối đa 4.7 GHz, socket LGA1700, hỗ trợ DDR4 và DDR5. Không có đồ họa tích hợp, cần card màn hình rời.'),
('cpu', 3, 'CPU-AMD-R5-7600', 'CPU AMD Ryzen 5 7600', 5790000, 5990000, 30, '6 nhân 12 luồng, xung tối đa 5.1 GHz, socket AM5, TDP 65W, có đồ họa tích hợp Radeon.'),
('cpu', 4, 'CPU-INTEL-U7-265K', 'CPU Intel Core Ultra 7 265K', 10490000, 12490000, 15, '20 nhân 20 luồng, xung tối đa 5.5 GHz, socket LGA1851, hỗ trợ DDR5. Phù hợp làm đồ họa, dựng phim và chơi game.'),
('cpu', 5, 'CPU-INTEL-I3-14100F', 'CPU Intel Core i3-14100F', 3190000, 3600000, 50, '4 nhân 8 luồng, xung tối đa 4.7 GHz, socket LGA1700. Không có đồ họa tích hợp, phù hợp cấu hình phổ thông.'),
('cpu', 6, 'CPU-AMD-R7-9700X', 'CPU AMD Ryzen 7 9700X', 9990000, 11990000, 20, '8 nhân 16 luồng kiến trúc Zen 5, xung tối đa 5.5 GHz, socket AM5, TDP 65W.'),
('cpu', 7, 'CPU-INTEL-I7-14700F', 'CPU Intel Core i7-14700F', 9490000, 11990000, 18, '20 nhân 28 luồng, xung tối đa 5.4 GHz, socket LGA1700. Không có đồ họa tích hợp.'),
('cpu', 8, 'CPU-AMD-R5-5600GT', 'CPU AMD Ryzen 5 5600GT', 4490000, 4790000, 35, '6 nhân 12 luồng, xung tối đa 4.6 GHz, socket AM4, đồ họa tích hợp Radeon. Phù hợp máy văn phòng, học tập.'),
('cpu', 9, 'CPU-AMD-R9-9950X', 'CPU AMD Ryzen 9 9950X', 17990000, NULL, 8, '16 nhân 32 luồng kiến trúc Zen 5, xung tối đa 5.7 GHz, socket AM5, TDP 170W. Dành cho dựng phim, render và lập trình.'),

-- Mainboard
('mainboard', 1, 'MB-MSI-B650M-GP-WIFI', 'Mainboard MSI B650M GAMING PLUS WIFI DDR5', 3850000, 4390000, 25, 'Socket AM5, chipset B650, chuẩn Micro ATX, 4 khe DDR5, M.2 NVMe, tích hợp Wi-Fi.'),
('mainboard', 2, 'MB-MSI-B760M-GP-WIFI-D4', 'Mainboard MSI B760M GAMING PLUS WIFI DDR4', 3350000, 3950000, 30, 'Socket LGA1700, chipset B760, chuẩn Micro ATX, 4 khe DDR4, M.2 NVMe, tích hợp Wi-Fi.'),
('mainboard', 3, 'MB-ASUS-TUF-B860M-PLUS-WIFI', 'Mainboard ASUS TUF GAMING B860M-PLUS WIFI DDR5', 5150000, 5750000, 18, 'Socket LGA1851 cho Intel Core Ultra, chipset B860, chuẩn Micro ATX, 4 khe DDR5, tích hợp Wi-Fi.'),
('mainboard', 4, 'MB-GIGABYTE-X870-EAGLE-WIFI7', 'Mainboard GIGABYTE X870 EAGLE WIFI7 DDR5', 6490000, 7990000, 12, 'Socket AM5, chipset X870, chuẩn ATX, 4 khe DDR5, PCIe 5.0, USB4, Wi-Fi 7.'),
('mainboard', 5, 'MB-ASUS-PRIME-B550M-A', 'Mainboard ASUS PRIME B550M-A DDR4', 2490000, 3990000, 30, 'Socket AM4, chipset B550, chuẩn Micro ATX, 4 khe DDR4, PCIe 4.0, 2 khe M.2.'),
('mainboard', 6, 'MB-ASROCK-B760M-PRO-RS-WIFI', 'Mainboard ASRock B760M Pro RS WiFi DDR5', 3290000, 3850000, 22, 'Socket LGA1700, chipset B760, chuẩn Micro ATX, 4 khe DDR5, M.2 NVMe, tích hợp Wi-Fi.'),
('mainboard', 7, 'MB-ASUS-H810M-K', 'Mainboard ASUS PRIME H810M-K DDR5', 2450000, 2750000, 35, 'Socket LGA1851 cho Intel Core Ultra, chipset H810, chuẩn Micro ATX, 2 khe DDR5. Phù hợp cấu hình tiết kiệm.'),

-- RAM
('ram', 1, 'RAM-CORSAIR-VRGB-D5-32G-6000', 'RAM Corsair Vengeance RGB 32GB (2x16GB) DDR5 6000MHz', 13990000, 14990000, 20, 'Kit 2 thanh 16GB DDR5 bus 6000MHz, tản nhiệt nhôm, đèn RGB.'),
('ram', 2, 'RAM-SSTC-D4-16G-3200', 'RAM SSTC 16GB (1x16GB) DDR4 3200MHz', 2990000, 3590000, 60, 'Một thanh 16GB DDR4 bus 3200MHz, phù hợp nâng cấp máy văn phòng và học tập.'),
('ram', 3, 'RAM-CORSAIR-VRGB-D5-16G-6000', 'RAM Corsair Vengeance RGB 16GB (1x16GB) DDR5 6000MHz', 7390000, 7990000, 25, 'Một thanh 16GB DDR5 bus 6000MHz, tản nhiệt nhôm, đèn RGB.'),
('ram', 4, 'RAM-PATRIOT-SIG-D5-16G-5200', 'RAM Patriot Signature Premium 16GB (1x16GB) DDR5 5200MHz', 5490000, 5990000, 40, 'Một thanh 16GB DDR5 bus 5200MHz, có tản nhiệt.'),
('ram', 5, 'RAM-CORSAIR-VRGB-D5-32G-5600', 'RAM Corsair Vengeance RGB 32GB (2x16GB) DDR5 5600MHz', 13890000, 14490000, 15, 'Kit 2 thanh 16GB DDR5 bus 5600MHz, tản nhiệt nhôm, đèn RGB.'),
('ram', 6, 'RAM-KINGSTON-FURY-D4-8G-3200', 'RAM Kingston FURY Beast 8GB (1x8GB) DDR4 3200MHz', 2190000, NULL, 60, 'Một thanh 8GB DDR4 bus 3200MHz, tản nhiệt nhôm.'),

-- Card màn hình
('card màn hình', 1, 'VGA-GIGABYTE-RTX5070-WF3OC', 'Card màn hình GIGABYTE GeForce RTX 5070 WINDFORCE OC SFF 12G', 29990000, 30990000, 10, '12GB GDDR7 192-bit, PCIe 5.0, DLSS 4, 3 quạt WINDFORCE. Chơi game 2K mượt mà.'),
('card màn hình', 2, 'VGA-MSI-RTX5060-SHADOW2X', 'Card màn hình MSI GeForce RTX 5060 SHADOW 2X OC 8GB', 13990000, 15490000, 25, '8GB GDDR7 128-bit, DLSS 4, thiết kế 2 quạt gọn gàng. Phù hợp chơi game Full HD.'),
('card màn hình', 3, 'VGA-ZOTAC-RTX5060TI-16G', 'Card màn hình ZOTAC GeForce RTX 5060 Ti Twin Edge OC 16GB', 19990000, 21990000, 15, '16GB GDDR7 128-bit, DLSS 4, 2 quạt. Dung lượng VRAM lớn cho game 2K và ứng dụng AI.'),
('card màn hình', 4, 'VGA-GIGABYTE-RTX5070TI-EAGLE', 'Card màn hình GIGABYTE GeForce RTX 5070 Ti EAGLE OC SFF 16G', 44990000, 46990000, 6, '16GB GDDR7 256-bit, DLSS 4, 3 quạt. Chơi game 2K tần số quét cao và 4K.'),
('card màn hình', 5, 'VGA-GIGABYTE-RTX3050-6G', 'Card màn hình GIGABYTE GeForce RTX 3050 WINDFORCE OC 6G', 6690000, 7090000, 30, '6GB GDDR6 96-bit, không cần nguồn phụ. Phù hợp game nhẹ và đồ họa cơ bản.'),
('card màn hình', 6, 'VGA-GIGABYTE-RTX5080-WF3OC', 'Card màn hình GIGABYTE GeForce RTX 5080 WINDFORCE OC SFF 16G', 64990000, 65990000, 4, '16GB GDDR7 256-bit, DLSS 4, 3 quạt. Dành cho chơi game 4K và dựng hình chuyên nghiệp.'),
('card màn hình', 7, 'VGA-GIGABYTE-RTX3060-12G', 'Card màn hình GIGABYTE GeForce RTX 3060 WINDFORCE OC 12G', 13690000, 14290000, 14, '12GB GDDR6 192-bit, 2 quạt. Phù hợp chơi game Full HD và học AI, đồ họa.'),
('card màn hình', 8, 'VGA-ASUS-RX6500XT-4G', 'Card màn hình ASUS Dual Radeon RX 6500 XT V2 OC 4GB', 3790000, 4990000, 28, '4GB GDDR6 64-bit, 2 quạt. Lựa chọn tiết kiệm cho game eSports.'),

-- Ổ cứng SSD
('ổ cứng ssd', 1, 'SSD-SAMSUNG-990PRO-2TB', 'SSD Samsung 990 PRO 2TB M.2 NVMe PCIe 4.0', 12900000, 14500000, 15, 'Chuẩn M.2 2280, đọc tới 7450 MB/s, ghi tới 6900 MB/s.'),
('ổ cứng ssd', 2, 'SSD-KINGSTON-NV3-1TB', 'SSD Kingston NV3 1TB M.2 NVMe PCIe 4.0', 4290000, 5990000, 50, 'Chuẩn M.2 2280, đọc tới 6000 MB/s, ghi tới 4000 MB/s.'),
('ổ cứng ssd', 3, 'SSD-WD-SN7100-1TB', 'SSD WD Black SN7100 1TB M.2 NVMe PCIe 4.0', 4450000, 5650000, 35, 'Chuẩn M.2 2280, đọc tới 7250 MB/s, ghi tới 6900 MB/s. Tối ưu cho chơi game.'),
('ổ cứng ssd', 4, 'SSD-KINGSTON-NV3-500GB', 'SSD Kingston NV3 500GB M.2 NVMe PCIe 4.0', 2990000, 5490000, 60, 'Chuẩn M.2 2280, đọc tới 5000 MB/s, ghi tới 3000 MB/s.'),
('ổ cứng ssd', 5, 'SSD-SAMSUNG-9100PRO-1TB', 'SSD Samsung 9100 PRO 1TB M.2 NVMe PCIe 5.0', 7350000, 8900000, 12, 'Chuẩn M.2 2280, PCIe 5.0, đọc tới 14700 MB/s, ghi tới 13300 MB/s.'),
('ổ cứng ssd', 6, 'SSD-WD-SN7100-2TB', 'SSD WD Black SN7100 2TB M.2 NVMe PCIe 4.0', 9500000, 11500000, 18, 'Chuẩn M.2 2280, đọc tới 7250 MB/s, ghi tới 6900 MB/s.'),

-- Ổ cứng HDD
('ổ cứng hdd', 1, 'HDD-SEAGATE-BARRACUDA-2TB', 'HDD Seagate BarraCuda 2TB 3.5 inch 7200RPM', 3990000, 4490000, 30, 'Chuẩn SATA III 6Gb/s, 7200RPM, cache 256MB. Phù hợp lưu trữ dữ liệu, phim ảnh.'),
('ổ cứng hdd', 2, 'HDD-WD-BLUE-1TB', 'HDD WD Blue 1TB 3.5 inch', 3690000, 3990000, 30, 'Chuẩn SATA III 6Gb/s, ổ lưu trữ phổ thông cho máy tính để bàn.'),
('ổ cứng hdd', 3, 'HDD-WD-BLUE-4TB', 'HDD WD Blue 4TB 3.5 inch', 5690000, 5890000, 20, 'Chuẩn SATA III 6Gb/s, dung lượng lớn cho lưu trữ và sao lưu.'),
('ổ cứng hdd', 4, 'HDD-SEAGATE-BARRACUDA-1TB', 'HDD Seagate BarraCuda 1TB 3.5 inch', 3090000, 3290000, 35, 'Chuẩn SATA III 6Gb/s, ổ lưu trữ phổ thông cho máy tính để bàn.'),

-- Nguồn máy tính
('nguồn máy tính', 1, 'PSU-CORSAIR-RM850E', 'Nguồn Corsair RM850e 850W 80 Plus Gold', 3290000, 3590000, 25, 'Công suất 850W, 80 Plus Gold, chuẩn ATX 3.0, dây rời toàn bộ. Phù hợp card RTX 5070 và RTX 5070 Ti.'),
('nguồn máy tính', 2, 'PSU-CORSAIR-CX650', 'Nguồn Corsair CX650 650W 80 Plus Bronze', 1390000, 1690000, 45, 'Công suất 650W, 80 Plus Bronze. Phù hợp cấu hình phổ thông.'),
('nguồn máy tính', 3, 'PSU-CORSAIR-RM750E', 'Nguồn Corsair RM750e 750W 80 Plus Gold', 2890000, NULL, 30, 'Công suất 750W, 80 Plus Gold, dây rời toàn bộ.'),
('nguồn máy tính', 4, 'PSU-MSI-A1000PL', 'Nguồn MSI PRO A1000PL PCIE5 1000W', 3650000, 4350000, 15, 'Công suất 1000W, hỗ trợ đầu cấp nguồn PCIe 5 cho card màn hình cao cấp.'),
('nguồn máy tính', 5, 'PSU-CORSAIR-CX750', 'Nguồn Corsair CX750 750W 80 Plus Bronze', 1690000, 1990000, 40, 'Công suất 750W, 80 Plus Bronze. Phù hợp cấu hình tầm trung.'),

-- Vỏ máy tính
('vỏ máy tính', 1, 'CASE-CORSAIR-FRAME-4000D', 'Vỏ máy tính Corsair FRAME 4000D Black', 1990000, 2250000, 20, 'Mid Tower hỗ trợ ATX, mặt trước lưới thoáng khí, hông kính cường lực.'),
('vỏ máy tính', 2, 'CASE-MSI-FORGE-320R', 'Vỏ máy tính MSI MAG FORGE 320R AIRFLOW', 1490000, NULL, 30, 'Vỏ Micro ATX, mặt trước thoáng khí, hông kính cường lực, có sẵn quạt.'),
('vỏ máy tính', 3, 'CASE-LIANLI-O11-VISION-COMPACT', 'Vỏ máy tính Lian Li O11 Vision Compact Black', 2990000, 3290000, 12, 'Mid Tower thiết kế kính liền mạch, hỗ trợ tản nhiệt nước 360mm.'),
('vỏ máy tính', 4, 'CASE-ASUS-A21-WHITE', 'Vỏ máy tính ASUS A21 White', 1690000, NULL, 22, 'Vỏ Micro ATX màu trắng, hỗ trợ mainboard cắm dây mặt sau, hông kính cường lực.'),
('vỏ máy tính', 5, 'CASE-CORSAIR-6500X-BLACK', 'Vỏ máy tính Corsair 6500X TG Black', 3990000, NULL, 10, 'Mid Tower hai khoang, kính cường lực mặt trước và mặt hông.'),

-- Tản nhiệt CPU
('tản nhiệt cpu', 1, 'COOLER-CM-ATMOS-360', 'Tản nhiệt nước Cooler Master MasterLiquid 360 Atmos ARGB', 2990000, 3990000, 15, 'Tản nhiệt nước AIO, radiator 360mm, 3 quạt 120mm ARGB. Hỗ trợ Intel và AMD.'),
('tản nhiệt cpu', 2, 'COOLER-DEEPCOOL-AG400-ARGB', 'Tản nhiệt khí DEEPCOOL AG400 ARGB', 390000, 790000, 60, 'Tháp đơn 4 ống đồng, quạt 120mm ARGB. Hỗ trợ Intel và AMD.'),
('tản nhiệt cpu', 3, 'COOLER-DEEPCOOL-AK400-DIGITAL', 'Tản nhiệt khí DEEPCOOL AK400 DIGITAL ARGB', 990000, NULL, 30, 'Tháp đơn 4 ống đồng, màn hình hiển thị nhiệt độ CPU, đèn ARGB.'),
('tản nhiệt cpu', 4, 'COOLER-DEEPCOOL-MYSTIQUE-360', 'Tản nhiệt nước DEEPCOOL MYSTIQUE 360', 3990000, 4490000, 10, 'Tản nhiệt nước AIO, radiator 360mm, màn hình LCD trên mặt bơm.'),
('tản nhiệt cpu', 5, 'COOLER-CM-HYPER-620S', 'Tản nhiệt khí Cooler Master Hyper 620S', 790000, 990000, 35, 'Tháp đôi 6 ống đồng, 2 quạt 120mm. Hỗ trợ Intel và AMD.'),

-- Quạt tản nhiệt
('quạt tản nhiệt', 1, 'FAN-XIGMATEK-INFINITY-PRO3', 'Quạt tản nhiệt Xigmatek Infinity Pro 3 ARGB Black', 150000, NULL, 100, 'Quạt case 120mm, đèn ARGB.'),
('quạt tản nhiệt', 2, 'FAN-JONSBO-ZA120-WHITE', 'Quạt tản nhiệt Jonsbo ZA-120 White', 250000, 290000, 80, 'Quạt case 120mm màu trắng.');

-- =====================================================
-- 3. SẢN PHẨM, TỒN KHO VÀ LỊCH SỬ NHẬP KHO
-- =====================================================

-- created_at lùi dần theo position để trang "Mới nhất" xen kẽ các danh mục thay vì dồn một loại.
INSERT INTO products (id, category_id, name, description, sku, price, original_price, created_at)
SELECT s.id, c.id, s.name, s.description, s.sku, s.price, s.original_price,
       CURRENT_TIMESTAMP - s.position * INTERVAL '1' MINUTE
FROM seed_products s
JOIN categories c ON c.name_normalized = s.category
WHERE NOT EXISTS (
    SELECT 1 FROM products p WHERE p.sku = s.sku OR LOWER(p.name) = LOWER(s.name)
);

INSERT INTO inventories (id, product_id, quantity)
SELECT gen_random_uuid(), p.id, s.quantity
FROM seed_products s
JOIN products p ON p.id = s.id;

INSERT INTO inventory_events (id, product_id, event_type, quantity_change, description, idempotency_key)
SELECT gen_random_uuid(), p.id, 'STOCK_ADJUSTED', s.quantity, 'Nhập kho ban đầu', 'seed-' || s.sku
FROM seed_products s
JOIN products p ON p.id = s.id;

DROP TABLE seed_products;

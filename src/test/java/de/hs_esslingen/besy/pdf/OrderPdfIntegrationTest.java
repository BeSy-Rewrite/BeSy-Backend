package de.hs_esslingen.besy.pdf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.interactive.form.PDAcroForm;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.EmbeddedDatabaseConnection;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import de.hs_esslingen.besy.enums.AddressOwnerType;
import de.hs_esslingen.besy.enums.Gender;
import de.hs_esslingen.besy.enums.OrderStatus;
import de.hs_esslingen.besy.enums.PreferredList;
import de.hs_esslingen.besy.enums.VatType;
import de.hs_esslingen.besy.exceptions.NotFoundException;
import de.hs_esslingen.besy.models.Address;
import de.hs_esslingen.besy.models.Approval;
import de.hs_esslingen.besy.models.Invoice;
import de.hs_esslingen.besy.models.Item;
import de.hs_esslingen.besy.models.ItemId;
import de.hs_esslingen.besy.models.Order;
import de.hs_esslingen.besy.models.Person;
import de.hs_esslingen.besy.models.Quotation;
import de.hs_esslingen.besy.models.QuotationId;
import de.hs_esslingen.besy.models.Supplier;
import de.hs_esslingen.besy.models.User;
import de.hs_esslingen.besy.models.Vat;
import de.hs_esslingen.besy.repositories.AddressRepository;
import de.hs_esslingen.besy.repositories.InvoiceRepository;
import de.hs_esslingen.besy.repositories.ItemRepository;
import de.hs_esslingen.besy.repositories.OrderRepository;
import de.hs_esslingen.besy.repositories.PersonRepository;
import de.hs_esslingen.besy.repositories.QuotationRepository;
import de.hs_esslingen.besy.repositories.SupplierRepository;
import de.hs_esslingen.besy.repositories.UserRepository;
import de.hs_esslingen.besy.repositories.VatRepository;
import de.hs_esslingen.besy.services.OrderService;

/**
 * End-to-end test using the actual Spring context and actual repositories
 * (formerly {@code services.OrderPDFServiceIntegrationTest}).
 *
 * <p>
 * Deliberately NO assertions on exactly formatted amounts: the formatting is
 * frozen until step 14 (scale leak, no thousands separator) and is
 * corrected there. Amounts are therefore compared in normalized numerical form,
 * so that
 * this test survives the corrections. Exact field values are handled by the
 * snapshots in {@link OrderPdfGoldenTest}.
 */
@SpringBootTest
@AutoConfigureTestDatabase(connection = EmbeddedDatabaseConnection.H2)
@ActiveProfiles("test")
@Transactional
@Disabled("Activate once the test schema (H2 vs. Flyway/Postgres) is clarified - see step 14")
class OrderPdfIntegrationTest {

        @Autowired
        private OrderPDFService orderPDFService;
        @Autowired
        private OrderService orderService;
        @Autowired
        private OrderRepository orderRepository;
        @Autowired
        private SupplierRepository supplierRepository;
        @Autowired
        private ItemRepository itemRepository;
        @Autowired
        private InvoiceRepository invoiceRepository;
        @Autowired
        private PersonRepository personRepository;
        @Autowired
        private QuotationRepository quotationRepository;
        @Autowired
        private AddressRepository addressRepository;
        @Autowired
        private UserRepository userRepository;
        @Autowired
        private VatRepository vatRepository;

        @AfterEach
        void tearDown() {
                quotationRepository.deleteAll();
                itemRepository.deleteAll();
                invoiceRepository.deleteAll();
                orderRepository.deleteAll();
                supplierRepository.deleteAll();
                personRepository.deleteAll();
                addressRepository.deleteAll();
                userRepository.deleteAll();
                vatRepository.deleteAll();
        }

        @Test
        void should_throw_not_found_when_order_missing() {
                assertThrows(NotFoundException.class, () -> orderPDFService.generateOrderPDF(9999L));
        }

        @Test
        void should_generate_pdf_end_to_end_with_expected_fields() throws IOException {
                Vat vat19 = new Vat();
                vat19.setValue(BigDecimal.valueOf(19));
                vat19.setDescription("VAT19");
                vatRepository.save(vat19);

                Address supplierAddress = address(AddressOwnerType.Supplier, "Supplier St", "10", "12345",
                                "SupplierTown");
                Address deliveryAddress = address(AddressOwnerType.Person, "Delivery St", "1", "11111", "DeliveryTown");
                Address invoiceAddress = address(AddressOwnerType.Person, "Invoice St", "2", "22222", "InvoiceTown");
                addressRepository.saveAll(List.of(supplierAddress, deliveryAddress, invoiceAddress));

                Supplier supplier = new Supplier();
                supplier.setName("Supplier GmbH");
                supplier.setEmail("supplier@example.com");
                supplier.setAddress(supplierAddress);
                supplier = supplierRepository.save(supplier);

                User user = new User();
                user.setName("Jane");
                user.setSurname("Doe");
                user.setEmail("jane.doe@example.com");
                user = userRepository.save(user);

                Person deliveryPerson = personRepository.save(person("Delivery", "Person", Gender.m, deliveryAddress));
                Person invoicePerson = personRepository.save(person("Invoice", "Person", Gender.f, invoiceAddress));

                Order order = new Order();
                order.setContentDescription("Test Order");
                order.setStatus(OrderStatus.IN_PROGRESS);
                order.setPrimaryCostCenterId("CC-1");
                order.setSecondaryCostCenterId("CC-2");
                order.setBookingYear("25");
                order.setAutoIndex((short) 7);
                order.setCreatedDate(LocalDateTime.of(2025, 1, 15, 10, 30));
                order.setSupplierId(supplier.getId());
                order.setOwner(user);
                order.setOwnerId(user.getId());
                order.setQuotePrice(BigDecimal.valueOf(100));
                order.setCommentForSupplier("Comment");
                order.setPercentageDiscount(BigDecimal.valueOf(10));
                order.setDeliveryPersonId(deliveryPerson.getId());
                order.setInvoicePersonId(invoicePerson.getId());
                order.setDeliveryAddress(deliveryAddress);
                order.setInvoiceAddress(invoiceAddress);
                order.setDfgKey("DFG-1");

                Approval approval = new Approval();
                approval.setOrder(order);
                approval.setOrderId(order.getId());
                approval.setFlagEdvPermission(false);
                approval.setFlagFurniturePermission(false);
                approval.setFlagFurnitureRoom(false);
                approval.setFlagInvestmentRoom(false);
                approval.setFlagInvestmentStructuralMeasures(false);
                approval.setFlagMediaPermission(false);
                order.setApproval(approval);

                order = orderRepository.save(order);

                // Shared VAT instance -> Single-VAT branch
                itemRepository.saveAll(List.of(
                                item(order, 1, "Item A", BigDecimal.valueOf(10), 2L, vat19),
                                item(order, 2, "Item B", BigDecimal.valueOf(5), 4L, vat19)));

                Invoice invoice = new Invoice();
                invoice.setId("INV-1");
                invoice.setCostCenterId("CC-1");
                invoice.setOrderId(order.getId());
                invoice.setPrice(BigDecimal.valueOf(40));
                invoice.setDate(LocalDate.of(2025, 1, 20));
                invoice.setComment("Invoice comment");
                invoice.setCreatedDate(order.getCreatedDate().atOffset(ZoneOffset.UTC));
                invoiceRepository.save(invoice);

                Quotation quotation = new Quotation();
                quotation.setId(new QuotationId(order.getId(), (short) 1));
                quotation.setOrder(order);
                quotation.setQuoteDate(LocalDate.of(2025, 1, 5));
                quotation.setPrice(BigDecimal.valueOf(50));
                quotation.setCompanyName("Quote Co");
                quotation.setCompanyCity("Quote City");
                quotationRepository.save(quotation);

                byte[] generatedPdf = orderPDFService.generateOrderPDF(order.getId());

                assertNotNull(generatedPdf);
                assertTrue(generatedPdf.length > 0);

                try (PDDocument document = Loader.loadPDF(generatedPdf)) {
                        PDAcroForm form = document.getDocumentCatalog().getAcroForm();
                        assertNotNull(form);

                        assertEquals(orderService.getOrderNumber(order).orElseThrow(),
                                        fieldValue(form, "Formular1[0].#subform[0].Header[0].Rechnungsnummer[0]"));

                        String companyAddress = fieldValue(form, "Formular1[0].#subform[0].Header[0].Textfeld1[0]");
                        assertTrue(companyAddress.contains("Supplier GmbH"));
                        assertTrue(companyAddress.contains("Supplier St"));
                        assertTrue(companyAddress.contains("12345"));
                        assertTrue(companyAddress.contains("SupplierTown"));
                        assertTrue(fieldValue(form, "Formular1[0].#subform[0].Header[0].Fax[2]")
                                        .contains("supplier@example.com"));

                        assertEquals("Item A", fieldValue(form, "Formular1[0].#subform[0].Body[0].Beschreibung[0]"));
                        assertEquals("2", fieldValue(form, "Formular1[0].#subform[0].Body[0].Menge[0]"));
                        assertAmountEquals(fieldValue(form, "Formular1[0].#subform[0].Body[0].Stückpreis[0]"),
                                        BigDecimal.valueOf(10));
                        assertAmountEquals(fieldValue(form, "Formular1[0].#subform[0].Body[0].Betrag[0]"),
                                        BigDecimal.valueOf(20));

                        BigDecimal expectedSubTotal = BigDecimal.valueOf(40);
                        BigDecimal expectedNetTotal = expectedSubTotal
                                        .multiply(BigDecimal.valueOf(100).subtract(order.getPercentageDiscount()))
                                        .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
                        BigDecimal expectedTotal = expectedNetTotal
                                        .multiply(BigDecimal.valueOf(100).add(vat19.getValue()))
                                        .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);

                        assertAmountEquals(fieldValue(form, "Formular1[0].#subform[0].Body[0].Zwischensumme[0]"),
                                        expectedSubTotal);
                        assertAmountEquals(fieldValue(form, "Formular1[0].#subform[0].Body[0].Nettosumme[1]"),
                                        expectedNetTotal);
                        assertAmountEquals(fieldValue(form, "Formular1[0].#subform[0].Body[0].Gesamtsumme[0]"),
                                        expectedTotal);
                        assertAmountEquals(fieldValue(form, "Formular1[0].#subform[0].Body[0].MwStSatz[0]"),
                                        BigDecimal.valueOf(19));
                }
        }

        private static Address address(AddressOwnerType ownerType, String street, String buildingNumber,
                        String postalCode, String town) {
                Address address = new Address();
                address.setOwnerType(ownerType);
                address.setStreet(street);
                address.setBuildingNumber(buildingNumber);
                address.setPostalCode(postalCode);
                address.setTown(town);
                return address;
        }

        private static Person person(String name, String surname, Gender gender, Address address) {
                Person person = new Person();
                person.setName(name);
                person.setSurname(surname);
                person.setGender(gender);
                person.setAddress(address);
                return person;
        }

        private static Item item(Order order, int itemId, String name, BigDecimal price, long quantity, Vat vat) {
                Item item = new Item();
                item.setId(new ItemId(order.getId(), itemId));
                item.setOrder(order);
                item.setName(name);
                item.setPricePerUnit(price);
                item.setQuantity(quantity);
                item.setQuantityUnit("pcs");
                item.setArticleId("A-" + itemId);
                item.setComment("Comment");
                item.setVat(vat);
                item.setVatValue(vat.getValue());
                item.setPreferredList(PreferredList.RZ);
                item.setPreferredListNumber("PL-" + itemId);
                item.setVatType(VatType.NETTO);
                item.setMigratedToInsy(false);
                return item;
        }

        private static String fieldValue(PDAcroForm form, String name) {
                return form.getField(name).getValueAsString();
        }

        /**
         * Compares amounts numerically, independently of separators, currency and
         * scale.
         */
        private static void assertAmountEquals(String actual, BigDecimal expected) {
                String normalized = actual.replace("\u00A0", "").replace(".", "").replace(',', '.');
                Matcher matcher = Pattern.compile("-?\\d+(?:\\.\\d+)?").matcher(normalized);
                assertTrue(matcher.find(), "No numeric amount found in: " + actual);
                BigDecimal parsed = new BigDecimal(matcher.group());
                assertEquals(0, parsed.compareTo(expected), "Expected amount " + expected + " but got " + parsed);
        }
}

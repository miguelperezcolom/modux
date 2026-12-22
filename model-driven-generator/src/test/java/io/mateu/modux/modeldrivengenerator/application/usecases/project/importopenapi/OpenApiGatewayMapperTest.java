package io.mateu.modux.modeldrivengenerator.application.usecases.project.importopenapi;

import io.mateu.modux.modeldrivengenerator.domain.aggregates.gateway.vo.GatewayAuthType;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.GatewayOperationEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity;
import io.mateu.modux.modeldrivengenerator.domain.shared.FieldDataType;
import io.swagger.parser.OpenAPIParser;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OpenApiGatewayMapperTest {

    private static final String SPEC = """
            openapi: 3.0.0
            info:
              title: Pet Store
              version: 1.0.0
            servers:
              - url: https://api.petstore.example/v1
            paths:
              /pets:
                get:
                  operationId: listPets
                  responses:
                    '200':
                      content:
                        application/json:
                          schema:
                            type: array
                            items:
                              $ref: '#/components/schemas/Pet'
                post:
                  operationId: createPet
                  requestBody:
                    content:
                      application/json:
                        schema:
                          $ref: '#/components/schemas/Pet'
                  responses:
                    '201':
                      content:
                        application/json:
                          schema:
                            $ref: '#/components/schemas/Pet'
              /pets/{petId}:
                get:
                  operationId: getPet
                  parameters:
                    - name: petId
                      in: path
                      required: true
                      schema:
                        type: integer
                    - name: expand
                      in: query
                      required: false
                      schema:
                        type: string
                    - name: X-Trace-Id
                      in: header
                      required: false
                      schema:
                        type: string
                    - name: session
                      in: cookie
                      required: false
                      schema:
                        type: string
                  responses:
                    '200':
                      content:
                        application/json:
                          schema:
                            $ref: '#/components/schemas/Pet'
            components:
              securitySchemes:
                apiKey:
                  type: apiKey
                  in: header
                  name: X-API-Key
              schemas:
                Pet:
                  type: object
                  properties:
                    id:
                      type: integer
                    name:
                      type: string
                    birthDate:
                      type: string
                      format: date
                    owner:
                      $ref: '#/components/schemas/Owner'
                Owner:
                  type: object
                  properties:
                    email:
                      type: string
            """;

    private OpenApiGatewayMapper.Result map() {
        var openApi = new OpenAPIParser().readContents(SPEC, null, null).getOpenAPI();
        return OpenApiGatewayMapper.map(openApi);
    }

    @Test
    void builds_typed_models_from_schemas() {
        var result = map();

        assertEquals(2, result.models().size(), "expected a model per schema");
        var pet = model(result.models(), "Pet");
        var owner = model(result.models(), "Owner");

        assertEquals(FieldDataType.integer, field(pet, "id").type());
        assertEquals(FieldDataType.string, field(pet, "name").type());
        assertEquals(FieldDataType.date, field(pet, "birthDate").type());

        // a $ref property becomes a non-basic field pointing at the referenced model
        var ownerField = field(pet, "owner");
        assertFalse(ownerField.basicType());
        assertEquals(owner.id(), ownerField.modelId());
    }

    @Test
    void wires_operations_to_request_and_response_models() {
        var result = map();
        var pet = model(result.models(), "Pet");

        var createPet = op(result.operations(), "createPet");
        assertEquals("POST", createPet.httpMethod());
        assertEquals(pet.id(), createPet.inputModelId());
        assertEquals(pet.id(), createPet.outputModelId());

        // array-of-$ref response resolves to the element model
        var listPets = op(result.operations(), "listPets");
        assertEquals(pet.id(), listPets.outputModelId());
    }

    @Test
    void the_default_error_response_is_not_the_output_of_an_operation_that_declares_success() {
        var spec = """
                openapi: 3.0.0
                info: { title: Pets, version: 1.0.0 }
                paths:
                  /pets:
                    post:
                      operationId: createPets
                      responses:
                        '201':
                          description: Null response
                        default:
                          description: unexpected error
                          content:
                            application/json:
                              schema:
                                $ref: '#/components/schemas/Error'
                  /pets/{id}:
                    get:
                      operationId: anything
                      responses:
                        default:
                          description: whatever it answers
                          content:
                            application/json:
                              schema:
                                $ref: '#/components/schemas/Error'
                components:
                  schemas:
                    Error:
                      type: object
                      properties:
                        message: { type: string }
                """;
        var result = OpenApiGatewayMapper.map(new OpenAPIParser().readContents(spec, null, null).getOpenAPI());
        assertEquals(null, op(result.operations(), "createPets").outputModelId());
        // with no success code declared, `default` is all the contract says about the answer
        assertEquals(model(result.models(), "Error").id(), op(result.operations(), "anything").outputModelId());
    }

    @Test
    void captures_path_query_header_and_cookie_parameters() {
        var getPet = op(map().operations(), "getPet");
        assertEquals(4, getPet.parameters().size());
        var petId = getPet.parameters().stream().filter(p -> p.name().equals("petId")).findFirst().orElseThrow();
        assertEquals("path", petId.location());
        assertEquals("integer", petId.type());
        assertTrue(petId.required());
        var expand = getPet.parameters().stream().filter(p -> p.name().equals("expand")).findFirst().orElseThrow();
        assertEquals("query", expand.location());
        var trace = getPet.parameters().stream().filter(p -> p.name().equals("X-Trace-Id")).findFirst().orElseThrow();
        assertEquals("header", trace.location());
        var session = getPet.parameters().stream().filter(p -> p.name().equals("session")).findFirst().orElseThrow();
        assertEquals("cookie", session.location());
    }

    @Test
    void infers_auth_from_security_scheme() {
        var auth = map().auth();
        assertEquals(GatewayAuthType.ApiKey, auth.type());
        assertEquals("X-API-Key", auth.apiKeyHeaderName());
    }

    private static ModelEntity model(List<ModelEntity> models, String name) {
        return models.stream().filter(m -> m.name().equals(name)).findFirst().orElseThrow();
    }

    private static ModelFieldEntity field(ModelEntity model, String name) {
        var f = model.fields().stream().filter(x -> x.name().equals(name)).findFirst().orElse(null);
        assertNotNull(f, "field " + name + " missing in model " + model.name());
        return f;
    }

    private static GatewayOperationEntity op(List<GatewayOperationEntity> ops, String name) {
        var o = ops.stream().filter(x -> x.name().equals(name)).findFirst().orElse(null);
        assertTrue(o != null, "operation " + name + " missing");
        return o;
    }

    private static final String NESTED = """
            openapi: 3.0.0
            info: { title: Rsv, version: "1" }
            paths:
              /hotels/{hotelId}/reservations:
                post:
                  operationId: postReservation
                  requestBody:
                    content:
                      application/json:
                        schema: { $ref: '#/components/schemas/CreateReservation' }
                  responses:
                    '201': { description: created }
              /hotels/{hotelId}/reservations/{id}:
                delete:
                  operationId: cancelReservation
                  responses:
                    '200': { description: ok }
              /hotels/{hotelId}/blocks:
                get:
                  operationId: getBlocks
                  responses:
                    '200':
                      content:
                        application/json:
                          schema: { $ref: '#/components/schemas/Blocks' }
            components:
              schemas:
                CreateReservation:
                  type: object
                  properties:
                    reservations:
                      type: array
                      items: { $ref: '#/components/schemas/Reservation' }
                Reservation:
                  type: object
                  properties:
                    roomStay: { $ref: '#/components/schemas/RoomStay' }
                RoomStay:
                  type: object
                  properties:
                    arrivalDate: { type: string, format: date }
                Blocks:
                  type: object
                  properties:
                    count: { type: integer }
            """;

    @Test
    void a_list_of_another_model_is_typed() {
        var result = OpenApiGatewayMapper.map(new OpenAPIParser().readContents(NESTED, null, null).getOpenAPI());
        var reservations = model(result.models(), "CreateReservation").fields().get(0);
        assertFalse(reservations.basicType());
        assertEquals(FieldDataType.array, reservations.type());
        assertEquals(model(result.models(), "Reservation").id(), reservations.modelId());
    }

    @Test
    void only_the_chosen_operations_and_the_models_they_reach() {
        var api = new OpenAPIParser().readContents(NESTED, null, null).getOpenAPI();
        var result = OpenApiGatewayMapper.map(api, List.of("postReservation", "DELETE /hotels/{hotelId}/reservations/{id}"));
        assertEquals(List.of("postReservation", "cancelReservation"), result.operations().stream().map(GatewayOperationEntity::name).toList());
        assertEquals(List.of("CreateReservation", "Reservation", "RoomStay"), result.models().stream().map(ModelEntity::name).toList());

        var error = org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> OpenApiGatewayMapper.map(api, List.of("postReservation", "putReservation")));
        assertTrue(error.getMessage().contains("putReservation"));
    }

    /** The shape of a hotel PMS vendor's published specs (Swagger 2): what a real spec does that a tidy one does not. */
    @Test
    void a_real_spec_wraps_references_shares_parameters_and_hides_its_credentials_in_headers() {
        var spec = """
                swagger: "2.0"
                info: { title: Rsv, version: "1" }
                basePath: /rsv/v1
                paths:
                  /hotels/{hotelId}/reservations:
                    post:
                      operationId: postReservation
                      produces: [application/json;charset=UTF-8]
                      parameters:
                        - { name: hotelId, in: path, required: true, type: string }
                        - name: createReservation
                          in: body
                          required: true
                          schema:
                            allOf:
                              - $ref: '#/definitions/CreateReservation'
                              - example: { reservations: [] }
                        - $ref: '#/parameters/authKey'
                        - $ref: '#/parameters/x-app-key'
                        - $ref: '#/parameters/x-hotelid'
                        - $ref: '#/parameters/x-request-id'
                      responses:
                        '201':
                          description: created
                          schema: { $ref: '#/definitions/Created' }
                parameters:
                  authKey: { name: authorization, in: header, required: true, type: string }
                  x-app-key: { name: x-app-key, in: header, required: true, type: string }
                  x-hotelid: { name: x-hotelid, in: header, required: true, type: string }
                  x-request-id: { name: x-request-id, in: header, type: string }
                definitions:
                  CreateReservation:
                    type: object
                    properties:
                      note: { type: string }
                  Created:
                    type: object
                    properties:
                      reservationIdList: { $ref: '#/definitions/reservationIdList' }
                  reservationIdList:
                    type: array
                    items: { $ref: '#/definitions/UniqueId' }
                  UniqueId:
                    type: object
                    properties:
                      id: { type: string }
                      type: { type: string }
                """;
        var result = OpenApiGatewayMapper.map(new OpenAPIParser().readContents(spec, null, null).getOpenAPI());
        var post = op(result.operations(), "postReservation");
        assertEquals(model(result.models(), "CreateReservation").id(), post.inputModelId());
        assertEquals(model(result.models(), "Created").id(), post.outputModelId());
        assertEquals(List.of("hotelId", "x-hotelid"), post.parameters().stream().map(p -> p.name()).toList());
        assertEquals(GatewayAuthType.BearerToken, result.auth().type());
        assertEquals("x-app-key", result.auth().apiKeyHeaderName());
        // a named array is a list of its element, not a model of its own
        var ids = model(result.models(), "Created").fields().get(0);
        assertEquals(FieldDataType.array, ids.type());
        assertEquals(model(result.models(), "UniqueId").id(), ids.modelId());
        assertTrue(result.models().stream().noneMatch(m -> m.name().equals("reservationIdList")));
    }

    @Test
    void a_named_enum_is_a_basic_field_not_an_empty_model() {
        var spec = """
                openapi: 3.0.0
                info: {title: CRM, version: '1'}
                paths:
                  /profiles:
                    post:
                      operationId: postProfile
                      requestBody:
                        content:
                          application/json:
                            schema: {$ref: '#/components/schemas/profile'}
                      responses:
                        '201': {description: created}
                components:
                  schemas:
                    profile:
                      type: object
                      properties:
                        profileType: {$ref: '#/components/schemas/profileTypeType'}
                        name: {type: string}
                    profileTypeType:
                      type: string
                      enum: [Guest, Company, Agent]
                """;
        var result = OpenApiGatewayMapper.map(new OpenAPIParser().readContents(spec, null, null).getOpenAPI());

        assertTrue(result.models().stream().noneMatch(m -> m.name().equals("profileTypeType")));
        var profile = result.models().stream().filter(m -> m.name().equals("profile")).findFirst().orElseThrow();
        var type = profile.fields().stream().filter(f -> f.name().equals("profileType")).findFirst().orElseThrow();
        assertTrue(type.basicType());
        assertEquals(FieldDataType.string, type.type());
        assertEquals(null, type.modelId());
    }

    @Test
    void an_object_declared_in_place_becomes_a_model_of_its_own() {
        // a PMS spec: hotelReservationType.reservationProfiles is {type: object, properties: {reservationProfile: [...]}}
        var spec = """
                openapi: 3.0.0
                info: { title: Rsv, version: 1.0.0 }
                paths:
                  /reservations:
                    post:
                      operationId: postReservation
                      requestBody:
                        content:
                          application/json:
                            schema: {$ref: '#/components/schemas/reservation'}
                      responses:
                        '201': {description: created}
                components:
                  schemas:
                    reservation:
                      type: object
                      properties:
                        reservationProfiles:
                          type: object
                          properties:
                            reservationProfile:
                              type: array
                              items: {$ref: '#/components/schemas/profileRef'}
                        tags:
                          type: array
                          items:
                            type: object
                            properties:
                              code: {type: string}
                    profileRef:
                      type: object
                      properties:
                        id: {type: string}
                """;
        var result = OpenApiGatewayMapper.map(new OpenAPIParser().readContents(spec, null, null).getOpenAPI());

        var reservation = model(result.models(), "reservation");
        var profiles = reservation.fields().stream().filter(f -> f.name().equals("reservationProfiles")).findFirst().orElseThrow();
        var nested = model(result.models(), "reservationReservationProfiles");
        assertEquals(nested.id(), profiles.modelId());
        assertEquals(model(result.models(), "profileRef").id(),
                nested.fields().stream().filter(f -> f.name().equals("reservationProfile")).findFirst().orElseThrow().modelId());
        var tags = reservation.fields().stream().filter(f -> f.name().equals("tags")).findFirst().orElseThrow();
        assertEquals(FieldDataType.array, tags.type());
        assertEquals(model(result.models(), "reservationTags").id(), tags.modelId());
    }
}

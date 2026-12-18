package uk.gov.hmcts.reform.professionalapi.controller;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import feign.Request;
import feign.Response;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.MockitoAnnotations;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import uk.gov.hmcts.reform.professionalapi.controller.advice.ErrorResponse;
import uk.gov.hmcts.reform.professionalapi.controller.advice.ExternalApiException;
import uk.gov.hmcts.reform.professionalapi.controller.advice.ResourceNotFoundException;
import uk.gov.hmcts.reform.professionalapi.controller.feign.UserProfileFeignClient;
import uk.gov.hmcts.reform.professionalapi.controller.request.InvalidRequest;
import uk.gov.hmcts.reform.professionalapi.controller.request.NewUserCreationRequest;
import uk.gov.hmcts.reform.professionalapi.controller.request.OrganisationCreationRequest;
import uk.gov.hmcts.reform.professionalapi.controller.request.UserCreationRequest;
import uk.gov.hmcts.reform.professionalapi.controller.request.UserProfileCreationRequest;
import uk.gov.hmcts.reform.professionalapi.controller.request.validator.OrganisationCreationRequestValidator;
import uk.gov.hmcts.reform.professionalapi.controller.request.validator.impl.OrganisationIdentifierValidatorImpl;
import uk.gov.hmcts.reform.professionalapi.controller.response.BulkCustomerOrganisationsDetailResponse;
import uk.gov.hmcts.reform.professionalapi.controller.response.NewUserResponse;
import uk.gov.hmcts.reform.professionalapi.controller.response.OrganisationsDetailResponse;
import uk.gov.hmcts.reform.professionalapi.controller.response.OrganisationsDetailResponseV2;
import uk.gov.hmcts.reform.professionalapi.controller.response.UserProfileCreationResponse;
import uk.gov.hmcts.reform.professionalapi.domain.Organisation;
import uk.gov.hmcts.reform.professionalapi.domain.OrganisationStatus;
import uk.gov.hmcts.reform.professionalapi.domain.PaymentAccount;
import uk.gov.hmcts.reform.professionalapi.domain.PrdEnum;
import uk.gov.hmcts.reform.professionalapi.domain.PrdEnumId;
import uk.gov.hmcts.reform.professionalapi.domain.ProfessionalUser;
import uk.gov.hmcts.reform.professionalapi.domain.UserAccessType;
import uk.gov.hmcts.reform.professionalapi.domain.UserProfileUpdatedData;
import uk.gov.hmcts.reform.professionalapi.repository.PrdEnumRepository;
import uk.gov.hmcts.reform.professionalapi.repository.ProfessionalUserRepository;
import uk.gov.hmcts.reform.professionalapi.service.OrganisationService;
import uk.gov.hmcts.reform.professionalapi.service.PaymentAccountService;
import uk.gov.hmcts.reform.professionalapi.service.ProfessionalUserService;
import uk.gov.hmcts.reform.professionalapi.service.impl.PrdEnumServiceImpl;

import java.nio.charset.Charset;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

import static java.util.Collections.singletonList;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static uk.gov.hmcts.reform.professionalapi.controller.constants.ProfessionalApiConstants.ISO_DATE_TIME_FORMATTER;

@ExtendWith(MockitoExtension.class)
@SuppressWarnings("checkstyle:AbbreviationAsWordInName")
class SuperControllerTest {

    @InjectMocks
    private final SuperController superController = mock(SuperController.class, CALLS_REAL_METHODS);

    private OrganisationsDetailResponse organisationsDetailResponse;

    private BulkCustomerOrganisationsDetailResponse bulkCustomerOrganisationsDetailResponse;

    private OrganisationsDetailResponseV2 organisationsDetailResponseV2;
    private OrganisationService organisationServiceMock;
    private ProfessionalUserService professionalUserServiceMock;
    private PaymentAccountService paymentAccountServiceMock;
    private PrdEnumServiceImpl prdEnumServiceMock;
    private OrganisationCreationRequest organisationCreationRequest;
    private OrganisationCreationRequestValidator organisationCreationRequestValidatorMock;
    private OrganisationIdentifierValidatorImpl organisationIdentifierValidatorImplMock;
    private ProfessionalUserRepository professionalUserRepository;
    private PrdEnumRepository prdEnumRepository;
    private Organisation organisation;
    private ProfessionalUser professionalUser;
    private NewUserCreationRequest newUserCreationRequest;
    private UserProfileFeignClient userProfileFeignClient;
    private UserProfileUpdatedData userProfileUpdatedData;

    private final PrdEnumId prdEnumId1 = new PrdEnumId(10, "JURISD_ID");
    private final PrdEnumId prdEnumId2 = new PrdEnumId(13, "JURISD_ID");
    private final PrdEnumId prdEnumId3 = new PrdEnumId(3, "PRD_ROLE");

    private final PrdEnum anEnum1 = new PrdEnum(prdEnumId1, "PROBATE", "JURISD_ID");
    private final PrdEnum anEnum2 = new PrdEnum(prdEnumId2, "BULKSCAN", "JURISD_ID");
    private final PrdEnum anEnum3 = new PrdEnum(prdEnumId3, "pui-case-manager", "PRD_ROLE");

    private List<PrdEnum> prdEnumList;
    private List<String> jurisdEnumIds;

    @BeforeEach
    void setUp() {
        organisationCreationRequestValidatorMock = mock(OrganisationCreationRequestValidator.class);
        organisationServiceMock = mock(OrganisationService.class);
        professionalUserServiceMock = mock(ProfessionalUserService.class);
        paymentAccountServiceMock = mock(PaymentAccountService.class);
        prdEnumServiceMock = mock(PrdEnumServiceImpl.class);
        prdEnumRepository = mock(PrdEnumRepository.class);
        userProfileFeignClient = mock(UserProfileFeignClient.class);
        professionalUserRepository = mock(ProfessionalUserRepository.class);
        organisationIdentifierValidatorImplMock = mock(OrganisationIdentifierValidatorImpl.class);

        organisation = new Organisation("Org-Name", OrganisationStatus.PENDING, "sra-id",
                "companyN", false, "www.org.com");
        professionalUser = new ProfessionalUser("some-fname", "some-lname",
                "soMeone@somewhere.com", organisation);
        organisationsDetailResponse = new OrganisationsDetailResponse(singletonList(organisation),
                false, false, true);
        organisationsDetailResponseV2 = new OrganisationsDetailResponseV2(singletonList(organisation),
                false, false, true,true);

        prdEnumList = new ArrayList<>();
        prdEnumList.add(anEnum1);
        prdEnumList.add(anEnum2);
        prdEnumList.add(anEnum3);


        List<String> userRoles = new ArrayList<>();
        userRoles.add("pui-user-manager");
        HashSet<UserAccessType> userAccessTypes = new HashSet<>();
        userAccessTypes.add(new UserAccessType("jurisdictionId", "organisationProfileId", "accessTypeId", false));
        newUserCreationRequest = new NewUserCreationRequest("some-name", "some-last-name",
                "some@email.com", userRoles, false, userAccessTypes);
        UserCreationRequest userCreationRequest = new UserCreationRequest("some-fname", "some-lname",
                "some@email.com");
        organisationCreationRequest = new OrganisationCreationRequest("test", "PENDING", null,
                "sra-id", "false", "number02", "company-url", userCreationRequest,
                null, null);

        MockitoAnnotations.openMocks(this);
    }

    @Test
    void test_createOrganisationFrom() {
        ResponseEntity<?> actual = superController.createOrganisationFrom(organisationCreationRequest);

        assertThat(actual).isNotNull();
        assertThat(actual.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        verify(organisationCreationRequestValidatorMock, times(1))
                .validate(any(OrganisationCreationRequest.class));
        verify(organisationServiceMock, times(1))
                .createOrganisationFrom(organisationCreationRequest);
    }

    @Test
    void test_retrieveAllOrganisationOrById() {
        final HttpStatus expectedHttpStatus = HttpStatus.OK;

        when(organisationServiceMock.retrieveAllOrganisations(null, null)).thenReturn(organisationsDetailResponse);

        ResponseEntity<?> actual = superController.retrieveAllOrganisationsOrById(null, null, null, null, null);

        assertThat(actual.getBody()).isEqualTo(organisationsDetailResponse);
        assertThat(actual.getStatusCode()).isEqualTo(expectedHttpStatus);

        verify(organisationServiceMock, times(1)).retrieveAllOrganisations(null, null);
    }

    @Test
    void test_retrieveAllOrganisationsOrByIdWithSince() {
        final HttpStatus expectedHttpStatus = HttpStatus.OK;

        when(organisationServiceMock.retrieveAllOrganisations(any(LocalDateTime.class), any()))
                .thenReturn(organisationsDetailResponse);

        String since = "2019-08-16T15:00:41";
        LocalDateTime formattedSince = LocalDateTime.parse(since, ISO_DATE_TIME_FORMATTER);

        ResponseEntity<?> actual = superController.retrieveAllOrganisationsOrById(null, since,
                null, null, null);

        assertThat(actual.getBody()).isEqualTo(organisationsDetailResponse);
        assertThat(actual.getStatusCode()).isEqualTo(expectedHttpStatus);

        verify(organisationServiceMock, times(1)).retrieveAllOrganisations(formattedSince, null);
    }

    @Test
    void test_retrieveAllOrganisationsOrByIdWithSinceAndStatus() {
        final HttpStatus expectedHttpStatus = HttpStatus.OK;

        OrganisationsDetailResponse response = new OrganisationsDetailResponse(singletonList(organisation),
                false, false, true);
        response.setTotalRecords(100L);
        response.setMoreAvailable(true);
        when(organisationServiceMock.findByOrganisationStatus(any(), any(), any())).thenReturn(response);

        String since = "2019-08-16T15:00:41";
        String status = "ACTIVE";
        ResponseEntity<?> actual = superController.retrieveAllOrganisationsOrById(null, since,
                status, 1, 200);

        assertThat(actual.getBody()).isEqualTo(response);
        assertThat(actual.getStatusCode()).isEqualTo(expectedHttpStatus);
        assertThat(actual.getHeaders().get("total_records")).hasSizeGreaterThanOrEqualTo(1);
    }

    @Test
    void test_retrieveAllOrganisationWithPagination0_shouldThrowException() {
        assertThrows(InvalidRequest.class, () ->
            superController.retrieveAllOrganisationsOrById(null, null, null, 0, null));
    }


    @Test
    void test_retrieveAllOrganisationOrByIdForV2Api() {
        final HttpStatus expectedHttpStatus = HttpStatus.OK;

        when(organisationServiceMock.retrieveAllOrganisationsForV2Api(null, null))
                .thenReturn(organisationsDetailResponseV2);

        ResponseEntity<?> actual = superController
                .retrieveAllOrganisationsOrByIdForV2Api(null, null, null, null, null);

        assertThat(actual.getBody()).isEqualTo(organisationsDetailResponseV2);
        assertThat(actual.getStatusCode()).isEqualTo(expectedHttpStatus);

        verify(organisationServiceMock, times(1)).retrieveAllOrganisationsForV2Api(null, null);
    }

    @Test
    void test_retrieveAllOrganisationOrByIdForV2ApiWithSince() {
        final HttpStatus expectedHttpStatus = HttpStatus.OK;
        String since = "2019-08-16T15:00:41";
        LocalDateTime formattedSince = LocalDateTime.parse(since, ISO_DATE_TIME_FORMATTER);

        when(organisationServiceMock.retrieveAllOrganisationsForV2Api(formattedSince, null))
                .thenReturn(organisationsDetailResponseV2);

        ResponseEntity<?> actual = superController
                .retrieveAllOrganisationsOrByIdForV2Api(null, since, null, null, null);

        assertThat(actual.getBody()).isEqualTo(organisationsDetailResponseV2);
        assertThat(actual.getStatusCode()).isEqualTo(expectedHttpStatus);

        verify(organisationServiceMock, times(1)).retrieveAllOrganisationsForV2Api(formattedSince, null);
    }

    @Test
    void test_retrieveAllOrganisationForV2ApiWithPagination0_shouldThrowException() {
        assertThrows(InvalidRequest.class, () ->
                superController
                        .retrieveAllOrganisationsOrByIdForV2Api(null, null, null, 0, null));
    }

    @Test
    void test_retrievePaymentAccountByEmail() {
        String email = "some-email@test.com";
        final HttpStatus expectedHttpStatus = HttpStatus.OK;
        final List<PaymentAccount> paymentAccounts = new ArrayList<>();
        paymentAccounts.add(new PaymentAccount());
        organisation.setPaymentAccounts(paymentAccounts);

        when(paymentAccountServiceMock.findPaymentAccountsByEmail(email)).thenReturn(organisation);

        ResponseEntity<?> actual = superController.retrievePaymentAccountByUserEmail(email);

        assertThat(actual).isNotNull();
        assertThat(actual.getStatusCode()).isEqualTo(expectedHttpStatus);

        verify(paymentAccountServiceMock, times(1)).findPaymentAccountsByEmail(email);
    }

    @Test
    void test_InviteUserToOrganisation() throws JsonProcessingException {
        final HttpStatus expectedHttpStatus = HttpStatus.OK;
        String orgId = UUID.randomUUID().toString().substring(0, 7);
        newUserCreationRequest.setRoles(singletonList("pui-case-manager"));
        organisation.setStatus(OrganisationStatus.ACTIVE);

        when(organisationServiceMock.getOrganisationByOrgIdentifier(orgId)).thenReturn(organisation);
        lenient().when(professionalUserServiceMock.findProfessionalUserByEmailAddress("test@email.com"))
                .thenReturn(professionalUser);
        when(prdEnumServiceMock.findAllPrdEnums()).thenReturn(prdEnumList);

        UserProfileCreationResponse userProfileCreationResponse = new UserProfileCreationResponse();
        userProfileCreationResponse.setIdamId(UUID.randomUUID().toString());
        userProfileCreationResponse.setIdamRegistrationResponse(201);
        final UUID savedUserId = UUID.randomUUID();

        ObjectMapper mapper = new ObjectMapper();
        String body = mapper.writeValueAsString(userProfileCreationResponse);

        when(userProfileFeignClient.createUserProfile(any(UserProfileCreationRequest.class)))
                .thenReturn(Response.builder().request(mock(Request.class)).body(body, Charset.defaultCharset())
                        .status(200).build());

        when(professionalUserServiceMock.addNewUserToAnOrganisation(any(), eq(newUserCreationRequest.getRoles()),
                eq(prdEnumList))).thenAnswer(call -> {
                    ProfessionalUser newUser = call.getArgument(0);
                    newUser.setId(savedUserId);
                    return new NewUserResponse(newUser);
                });

        ResponseEntity<?> actual = superController.inviteUserToOrganisation(newUserCreationRequest, orgId);

        assertThat(actual).isNotNull();
        assertThat(actual.getStatusCode()).isEqualTo(expectedHttpStatus);

        verify(organisationServiceMock, times(1)).getOrganisationByOrgIdentifier(orgId);
        verify(professionalUserServiceMock, times(1))
                .findProfessionalUserByEmailAddress("some@email.com");
        verify(prdEnumServiceMock, times(1)).findAllPrdEnums();

        var invitedUser = ArgumentCaptor.forClass(ProfessionalUser.class);
        verify(professionalUserServiceMock)
                .saveAllUserAccessTypes(invitedUser.capture(), eq(newUserCreationRequest.getUserAccessTypes()));
        assertThat(invitedUser.getValue().getId()).isEqualTo(savedUserId);
        assertThat(invitedUser.getValue().getUserIdentifier()).isEqualTo(userProfileCreationResponse.getIdamId());
    }

    @Test
    void preservesUserProfileUnauthorisedWithoutWritingAccessTypes() {
        String orgId = organisation.getOrganisationIdentifier();
        organisation.setStatus(OrganisationStatus.ACTIVE);
        when(organisationServiceMock.getOrganisationByOrgIdentifier(orgId)).thenReturn(organisation);
        when(userProfileFeignClient.createUserProfile(any(UserProfileCreationRequest.class)))
                .thenReturn(Response.builder().request(mock(Request.class))
                        .body("{\"errorMessage\":\"Unauthorised\"}", Charset.defaultCharset())
                        .status(401).build());
        lenient().doThrow(new ExternalApiException(HttpStatus.INTERNAL_SERVER_ERROR, "Access write failed"))
                .when(professionalUserServiceMock).saveAllUserAccessTypes(any(), any());

        var response = superController.inviteUserToOrganisation(newUserCreationRequest, orgId);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(response.getBody()).isInstanceOfSatisfying(ErrorResponse.class,
                error -> assertThat(error.getErrorMessage()).isEqualTo("Unauthorised"));
        verify(userProfileFeignClient).createUserProfile(any(UserProfileCreationRequest.class));
        verify(professionalUserServiceMock, never()).addNewUserToAnOrganisation(any(), any(), any());
        verify(professionalUserServiceMock, never()).saveAllUserAccessTypes(any(), any());
        verify(professionalUserRepository, never()).save(any());
    }

    @Test
    void doesNotWriteAccessTypesWithoutACreatedUser() {
        String orgId = organisation.getOrganisationIdentifier();
        organisation.setStatus(OrganisationStatus.ACTIVE);
        when(organisationServiceMock.getOrganisationByOrgIdentifier(orgId)).thenReturn(organisation);
        when(userProfileFeignClient.createUserProfile(any(UserProfileCreationRequest.class)))
                .thenReturn(Response.builder().request(mock(Request.class)).status(204).build());

        var response = superController.inviteUserToOrganisation(newUserCreationRequest, orgId);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        verify(professionalUserServiceMock, never()).addNewUserToAnOrganisation(any(), any(), any());
        verify(professionalUserServiceMock, never()).saveAllUserAccessTypes(any(), any());
    }

    @Test
    void test_checkUserAlreadyExist() {
        String email = "test@email.com";
        when(professionalUserServiceMock.findProfessionalUserByEmailAddress(email)).thenReturn(professionalUser);

        assertThrows(HttpClientErrorException.class, () ->
                superController.checkUserAlreadyExist(email));

        verify(professionalUserServiceMock, times(1)).findProfessionalUserByEmailAddress(email);
    }

    @Test
    void test_checkUserAlreadyExistThrowsHttpClientErrorException() {
        String email = "test@email.com";
        when(professionalUserServiceMock.findProfessionalUserByEmailAddress(email)).thenReturn(null);

        assertDoesNotThrow(() ->
                superController.checkUserAlreadyExist(email));

        verify(professionalUserServiceMock, times(1)).findProfessionalUserByEmailAddress(email);
    }

    @Test
    void test_checkOrganisationIsActive() {
        when(organisationServiceMock.getOrganisationByOrgIdentifier(organisation.getOrganisationIdentifier()))
                .thenReturn(organisation);

        Organisation existingOrg = superController.checkOrganisationIsActive(organisation.getOrganisationIdentifier());

        assertThat(existingOrg)
                .isNotNull()
                .isEqualTo(organisation);

        verify(organisationServiceMock, times(1)).getOrganisationByOrgIdentifier(organisation
                .getOrganisationIdentifier());
    }

    @Test
    void test_ReInviteUserToOrganisation() throws JsonProcessingException {

        ReflectionTestUtils.setField(superController, "resendInviteEnabled", true);
        final HttpStatus expectedHttpStatus = HttpStatus.OK;
        newUserCreationRequest.setRoles(singletonList("pui-case-manager"));
        newUserCreationRequest.setResendInvite(true);
        organisation.setStatus(OrganisationStatus.ACTIVE);
        String orgId = UUID.randomUUID().toString().substring(0, 7);
        lenient().when(organisationServiceMock.getOrganisationByOrgIdentifier(orgId)).thenReturn(organisation);
        when(professionalUserServiceMock.findProfessionalUserByEmailAddress(any())).thenReturn(professionalUser);

        UserProfileCreationResponse userProfileCreationResponse = new UserProfileCreationResponse();
        userProfileCreationResponse.setIdamId(UUID.randomUUID().toString());
        userProfileCreationResponse.setIdamRegistrationResponse(201);
        professionalUser.setId(UUID.randomUUID());
        professionalUser.setUserIdentifier(userProfileCreationResponse.getIdamId());

        ObjectMapper mapper = new ObjectMapper();
        String body = mapper.writeValueAsString(userProfileCreationResponse);

        when(userProfileFeignClient.createUserProfile(any(UserProfileCreationRequest.class)))
                .thenReturn(Response.builder().request(mock(Request.class)).body(body, Charset.defaultCharset())
                        .status(200).build());

        ResponseEntity<?> actual = superController.inviteUserToOrganisation(newUserCreationRequest,
                professionalUser.getOrganisation().getOrganisationIdentifier());

        assertThat(actual).isNotNull();
        assertThat(actual.getStatusCode()).isEqualTo(expectedHttpStatus);

        verify(organisationServiceMock, times(1))
                .getOrganisationByOrgIdentifier(professionalUser.getOrganisation().getOrganisationIdentifier());
        verify(professionalUserServiceMock, times(1))
                .findProfessionalUserByEmailAddress("some@email.com");
        verify(prdEnumServiceMock, times(0)).findAllPrdEnums();
        verify(professionalUserServiceMock, never()).saveAllUserAccessTypes(any(), any());
        verify(professionalUserRepository, never()).save(any());
    }


    @Test
    void test_ReInviteUserToOrganisation_when_up_fails() throws JsonProcessingException {

        ReflectionTestUtils.setField(superController, "resendInviteEnabled", true);
        newUserCreationRequest.setRoles(singletonList("pui-case-manager"));
        newUserCreationRequest.setResendInvite(true);
        organisation.setStatus(OrganisationStatus.ACTIVE);
        String orgId = UUID.randomUUID().toString().substring(0, 7);
        lenient().when(organisationServiceMock.getOrganisationByOrgIdentifier(orgId)).thenReturn(organisation);
        when(professionalUserServiceMock.findProfessionalUserByEmailAddress(any())).thenReturn(professionalUser);

        ErrorResponse errorDetails = new ErrorResponse("errorMessage", "errorDescription",
                "23:13");
        String userId = UUID.randomUUID().toString();

        ObjectMapper mapper = new ObjectMapper();
        String body = mapper.writeValueAsString(errorDetails);

        when(userProfileFeignClient.createUserProfile(any(UserProfileCreationRequest.class))).thenReturn(Response
                .builder().request(mock(Request.class)).body(body, Charset.defaultCharset()).status(409).build());

        ResponseEntity<?> actual = superController.inviteUserToOrganisation(newUserCreationRequest, professionalUser
                .getOrganisation().getOrganisationIdentifier());

        assertThat(actual).isNotNull();
        assertThat(actual.getBody()).isExactlyInstanceOf(ErrorResponse.class);
        assertThat(actual.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        verify(organisationServiceMock, times(1))
                .getOrganisationByOrgIdentifier(professionalUser.getOrganisation().getOrganisationIdentifier());
        verify(professionalUserServiceMock, times(1))
                .findProfessionalUserByEmailAddress("some@email.com");
        verify(prdEnumServiceMock, times(0)).findAllPrdEnums();
        verify(professionalUserServiceMock, never()).saveAllUserAccessTypes(any(), any());
    }

    @Test
    void test_ReInviteUserToOrganisation_when_user_does_not_exists() {

        ReflectionTestUtils.setField(superController, "resendInviteEnabled", true);
        newUserCreationRequest.setRoles(singletonList("pui-case-manager"));
        newUserCreationRequest.setResendInvite(true);
        organisation.setStatus(OrganisationStatus.ACTIVE);
        String orgId = UUID.randomUUID().toString().substring(0, 7);
        when(organisationServiceMock.getOrganisationByOrgIdentifier(orgId)).thenReturn(organisation);
        when(professionalUserServiceMock.findProfessionalUserByEmailAddress(any())).thenReturn(null);

        final Throwable raisedException = catchThrowable(() -> superController
                .inviteUserToOrganisation(newUserCreationRequest, orgId));

        assertThat(raisedException).isExactlyInstanceOf(ResourceNotFoundException.class);

        verify(organisationServiceMock, times(1)).getOrganisationByOrgIdentifier(orgId);
        verify(professionalUserServiceMock, times(1))
                .findProfessionalUserByEmailAddress("some@email.com");
        verify(prdEnumServiceMock, times(0)).findAllPrdEnums();
    }

    @Test
    void test_ReinviteDoesntHappenwhenToggleOff() throws JsonProcessingException {
        ReflectionTestUtils.setField(superController, "resendInviteEnabled", false);
        final HttpStatus expectedHttpStatus = HttpStatus.OK;
        newUserCreationRequest.setRoles(singletonList("pui-case-manager"));
        newUserCreationRequest.setResendInvite(true);
        organisation.setStatus(OrganisationStatus.ACTIVE);
        String orgId = UUID.randomUUID().toString().substring(0, 7);
        when(organisationServiceMock.getOrganisationByOrgIdentifier(orgId)).thenReturn(organisation);
        lenient().when(professionalUserServiceMock.findProfessionalUserByEmailAddress("test@email.com"))
                .thenReturn(professionalUser);

        UserProfileCreationResponse userProfileCreationResponse = new UserProfileCreationResponse();
        userProfileCreationResponse.setIdamId(UUID.randomUUID().toString());
        userProfileCreationResponse.setIdamRegistrationResponse(201);
        String userId = UUID.randomUUID().toString();

        ObjectMapper mapper = new ObjectMapper();
        String body = mapper.writeValueAsString(userProfileCreationResponse);

        when(userProfileFeignClient.createUserProfile(any(UserProfileCreationRequest.class)))
                .thenReturn(Response.builder().request(mock(Request.class)).body(body, Charset.defaultCharset())
                        .status(200).build());

        ResponseEntity<?> actual = superController.inviteUserToOrganisation(newUserCreationRequest, orgId);

        assertThat(actual).isNotNull();
        assertThat(actual.getStatusCode()).isEqualTo(expectedHttpStatus);

        verify(organisationServiceMock, times(1)).getOrganisationByOrgIdentifier(orgId);
        verify(professionalUserServiceMock, times(1))
                .findProfessionalUserByEmailAddress("some@email.com");
        verify(prdEnumServiceMock, times(1)).findAllPrdEnums();
    }

    @Test
    void test_ReInviteUserToOrganisation_when_user_does_not_exists_in_organisation() {

        ReflectionTestUtils.setField(superController, "resendInviteEnabled", true);
        newUserCreationRequest.setRoles(singletonList("pui-case-manager"));
        newUserCreationRequest.setResendInvite(true);
        organisation.setStatus(OrganisationStatus.ACTIVE);
        String orgId = UUID.randomUUID().toString().substring(0, 7);
        when(organisationServiceMock.getOrganisationByOrgIdentifier(orgId)).thenReturn(organisation);
        when(professionalUserServiceMock.findProfessionalUserByEmailAddress(any())).thenReturn(professionalUser);

        final Throwable raisedException = catchThrowable(() -> superController
                .inviteUserToOrganisation(newUserCreationRequest, orgId));

        assertThat(raisedException).isExactlyInstanceOf(AccessDeniedException.class);

        verify(organisationServiceMock, times(1)).getOrganisationByOrgIdentifier(orgId);
        verify(professionalUserServiceMock, times(1))
                .findProfessionalUserByEmailAddress("some@email.com");
        verify(prdEnumServiceMock, times(0)).findAllPrdEnums();
    }

    @Test
    void testGetUserEmailThrows400WhenEmailIsNull() {
        HttpServletRequest httpRequest = mock(HttpServletRequest.class);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(httpRequest));
        when(httpRequest.getHeader(anyString())).thenReturn(null);

        assertThrows(InvalidRequest.class, () ->
                superController.getUserEmail(null));
    }

    @Test
    void testGetUserEmailUsesParamEmailWhenHeaderEmailNull() {
        HttpServletRequest httpRequest = mock(HttpServletRequest.class);
        String email = "test@test.com";

        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(httpRequest));
        when(httpRequest.getHeader(anyString())).thenReturn(null);

        assertThat(email).isEqualTo(superController.getUserEmail(email));

        verify(httpRequest, times(1)).getHeader("UserEmail");
    }

    @Test
    void testGetUserEmailFromHeader() {
        HttpServletRequest httpRequest = mock(HttpServletRequest.class);
        String email = "adil@praveen.com";

        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(httpRequest));
        when(httpRequest.getHeader(anyString())).thenReturn("adil@praveen.com");

        assertThat(email).isEqualTo(superController.getUserEmailFromHeader());

        verify(httpRequest, times(2)).getHeader("UserEmail");
    }

    @Test
    void testUpdateOrganisationWithMissingStatus() {
        organisationCreationRequest.setStatus(null);
        assertThrows(InvalidRequest.class,() ->
                superController.updateOrganisationById(organisationCreationRequest, "orgId"));
    }

    @Test
    void test_ReInviteUserToOrganisationWithDifferentIdToPrdId() throws JsonProcessingException {

        ReflectionTestUtils.setField(superController, "resendInviteEnabled", true);
        final HttpStatus expectedHttpStatus = HttpStatus.OK;
        newUserCreationRequest.setRoles(singletonList("pui-case-manager"));
        newUserCreationRequest.setResendInvite(true);
        organisation.setStatus(OrganisationStatus.ACTIVE);
        String orgId = UUID.randomUUID().toString().substring(0, 7);
        lenient().when(organisationServiceMock.getOrganisationByOrgIdentifier(orgId)).thenReturn(organisation);
        String userId = UUID.randomUUID().toString();
        professionalUser.setUserIdentifier(userId);
        when(professionalUserServiceMock.findProfessionalUserByEmailAddress(any())).thenReturn(professionalUser);

        UserProfileCreationResponse userProfileCreationResponse = new UserProfileCreationResponse();
        userProfileCreationResponse.setIdamId(UUID.randomUUID().toString());
        userProfileCreationResponse.setIdamRegistrationResponse(201);

        ObjectMapper mapper = new ObjectMapper();
        String body = mapper.writeValueAsString(userProfileCreationResponse);

        when(userProfileFeignClient.createUserProfile(any(UserProfileCreationRequest.class)))
                .thenReturn(Response.builder().request(mock(Request.class)).body(body, Charset.defaultCharset())
                        .status(200).build());

        ResponseEntity<?> actual = superController.inviteUserToOrganisation(newUserCreationRequest,
                professionalUser.getOrganisation().getOrganisationIdentifier());

        assertThat(actual).isNotNull();
        assertThat(actual.getStatusCode()).isEqualTo(expectedHttpStatus);
        assertThat(professionalUser.getUserIdentifier()).isEqualTo(userProfileCreationResponse.getIdamId());

        verify(organisationServiceMock, times(1))
                .getOrganisationByOrgIdentifier(professionalUser.getOrganisation().getOrganisationIdentifier());
        verify(professionalUserServiceMock, times(1))
                .findProfessionalUserByEmailAddress("some@email.com");
        verify(prdEnumServiceMock, times(0)).findAllPrdEnums();
        verify(professionalUserRepository, times(1)).save(professionalUser);
    }

}

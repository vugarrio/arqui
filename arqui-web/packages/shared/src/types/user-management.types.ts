export type UserStatus = 'ACTIVE' | 'INACTIVE' | 'SUSPENDED';

export interface AddressDto {
  street?: string;
  city?: string;
  zipCode?: string;
  country?: string;
}

export interface ManagedUser {
  id: string;
  firstName: string;
  lastName: string;
  email: string;
  address?: AddressDto;
  roles: string[];
  status: UserStatus;
}

export interface Role {
  id: string;
  name: string;
  description?: string;
}

export interface PageResponse<T> {
  content: T[];
  totalElements: number;
  totalPages: number;
  page: number;
  size: number;
}

export interface CreateUserRequest {
  firstName: string;
  lastName: string;
  email: string;
  password: string;
  address?: AddressDto;
}

export interface UpdateUserRequest {
  firstName: string;
  lastName: string;
  address?: AddressDto;
}

export interface AssignRolesRequest {
  roles: string[];
}

export interface ChangeUserStatusRequest {
  status: UserStatus;
}

export type SortDirection = 'ASC' | 'DESC';

export interface GetUsersParams {
  page?: number;
  size?: number;
  search?: string;
  status?: UserStatus;
  role?: string;
  sort?: string;
  direction?: SortDirection;
}

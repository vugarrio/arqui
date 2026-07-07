import type { ProductResponse, UpdateProductRequest } from '@arqui/shared';
import {
  PRODUCT_BRANDS,
  PRODUCT_CATEGORIES,
  PRODUCT_TAX_RATES,
} from '@arqui/shared';
import { zodResolver } from '@hookform/resolvers/zod';
import { useEffect } from 'react';
import { useForm } from 'react-hook-form';
import { Button } from '@/components/ui/button';
import {
  Form,
  FormControl,
  FormField,
  FormItem,
  FormLabel,
  FormMessage,
} from '@/components/ui/form';
import { Input } from '@/components/ui/input';
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from '@/components/ui/select';
import { Textarea } from '@/components/ui/textarea';
import type { UpdateProductFormValues } from '@/features/products/schemas/product.schema';
import { updateProductSchema } from '@/features/products/schemas/product.schema';

interface ProductEditFormProps {
  product: ProductResponse;
  onSave: (data: UpdateProductRequest) => Promise<void>;
  loading?: boolean;
}

export function ProductEditForm({
  product,
  onSave,
  loading = false,
}: ProductEditFormProps) {
  const readOnly = product.status === 'DISCONTINUED';

  const form = useForm<UpdateProductFormValues>({
    resolver: zodResolver(updateProductSchema),
    defaultValues: {
      name: product.name,
      description: product.description ?? '',
      mainImageUrl: product.mainImageUrl ?? '',
      categoryId: product.categoryId,
      brandId: product.brandId,
      taxRateId: product.taxRateId,
      digitalAssetRef: product.digitalAssetRef ?? '',
    },
  });

  useEffect(() => {
    form.reset({
      name: product.name,
      description: product.description ?? '',
      mainImageUrl: product.mainImageUrl ?? '',
      categoryId: product.categoryId,
      brandId: product.brandId,
      taxRateId: product.taxRateId,
      digitalAssetRef: product.digitalAssetRef ?? '',
    });
  }, [product, form]);

  async function onSubmit(values: UpdateProductFormValues) {
    await onSave({
      ...values,
      digitalAssetRef:
        product.type === 'DIGITAL' ? values.digitalAssetRef : undefined,
    });
  }

  return (
    <Form {...form}>
      <form onSubmit={form.handleSubmit(onSubmit)} className="space-y-4">
        <div className="grid grid-cols-2 gap-4">
          <FormItem>
            <FormLabel>SKU</FormLabel>
            <Input value={product.sku} disabled />
          </FormItem>
          <FormItem>
            <FormLabel>Tipo</FormLabel>
            <Input
              value={product.type === 'DIGITAL' ? 'Digital' : 'Físico'}
              disabled
            />
          </FormItem>
        </div>

        <FormField
          control={form.control}
          name="name"
          render={({ field }) => (
            <FormItem>
              <FormLabel>Nombre *</FormLabel>
              <FormControl>
                <Input {...field} disabled={readOnly} />
              </FormControl>
              <FormMessage />
            </FormItem>
          )}
        />

        <FormField
          control={form.control}
          name="description"
          render={({ field }) => (
            <FormItem>
              <FormLabel>Descripción</FormLabel>
              <FormControl>
                <Textarea rows={3} {...field} disabled={readOnly} />
              </FormControl>
              <FormMessage />
            </FormItem>
          )}
        />

        <div className="grid grid-cols-3 gap-4">
          <FormField
            control={form.control}
            name="categoryId"
            render={({ field }) => (
              <FormItem>
                <FormLabel>Categoría *</FormLabel>
                <Select
                  onValueChange={field.onChange}
                  value={field.value}
                  disabled={readOnly}
                >
                  <FormControl>
                    <SelectTrigger>
                      <SelectValue placeholder="Elegir" />
                    </SelectTrigger>
                  </FormControl>
                  <SelectContent>
                    {PRODUCT_CATEGORIES.map((c) => (
                      <SelectItem key={c.id} value={c.id}>
                        {c.label}
                      </SelectItem>
                    ))}
                  </SelectContent>
                </Select>
                <FormMessage />
              </FormItem>
            )}
          />
          <FormField
            control={form.control}
            name="brandId"
            render={({ field }) => (
              <FormItem>
                <FormLabel>Marca *</FormLabel>
                <Select
                  onValueChange={field.onChange}
                  value={field.value}
                  disabled={readOnly}
                >
                  <FormControl>
                    <SelectTrigger>
                      <SelectValue placeholder="Elegir" />
                    </SelectTrigger>
                  </FormControl>
                  <SelectContent>
                    {PRODUCT_BRANDS.map((b) => (
                      <SelectItem key={b.id} value={b.id}>
                        {b.label}
                      </SelectItem>
                    ))}
                  </SelectContent>
                </Select>
                <FormMessage />
              </FormItem>
            )}
          />
          <FormField
            control={form.control}
            name="taxRateId"
            render={({ field }) => (
              <FormItem>
                <FormLabel>IVA *</FormLabel>
                <Select
                  onValueChange={field.onChange}
                  value={field.value}
                  disabled={readOnly}
                >
                  <FormControl>
                    <SelectTrigger>
                      <SelectValue placeholder="Elegir" />
                    </SelectTrigger>
                  </FormControl>
                  <SelectContent>
                    {PRODUCT_TAX_RATES.map((t) => (
                      <SelectItem key={t.id} value={t.id}>
                        {t.label}
                      </SelectItem>
                    ))}
                  </SelectContent>
                </Select>
                <FormMessage />
              </FormItem>
            )}
          />
        </div>

        <FormField
          control={form.control}
          name="mainImageUrl"
          render={({ field }) => (
            <FormItem>
              <FormLabel>URL de imagen principal</FormLabel>
              <FormControl>
                <Input {...field} disabled={readOnly} />
              </FormControl>
              <FormMessage />
            </FormItem>
          )}
        />

        {product.type === 'DIGITAL' && (
          <FormField
            control={form.control}
            name="digitalAssetRef"
            render={({ field }) => (
              <FormItem>
                <FormLabel>Referencia de artefacto digital *</FormLabel>
                <FormControl>
                  <Input {...field} disabled={readOnly} />
                </FormControl>
                <FormMessage />
              </FormItem>
            )}
          />
        )}

        {!readOnly && (
          <div className="flex justify-end">
            <Button type="submit" disabled={loading}>
              {loading ? 'Guardando...' : 'Guardar cambios'}
            </Button>
          </div>
        )}
      </form>
    </Form>
  );
}

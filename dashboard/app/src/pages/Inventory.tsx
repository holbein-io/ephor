import { useState, useCallback, useRef } from 'react';
import { useSearchParams } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import { Search, Package } from 'lucide-react';
import { sbomService } from '../services/api';
import { UnreportedCvesList } from '../components/sbom/UnreportedCvesList';
import { Pagination } from '../components/Pagination';
import { ImageRef } from '../components/ImageRef';
import { cn } from '../utils';

type Tab = 'packages' | 'unreported';

const tabs: { key: Tab; label: string }[] = [
  { key: 'packages', label: 'Packages' },
  { key: 'unreported', label: 'Unreported CVEs' },
];

export function Inventory() {
  const [searchParams, setSearchParams] = useSearchParams();
  const tabParam = searchParams.get('tab') as Tab | null;
  const activeTab: Tab = tabs.some(t => t.key === tabParam) ? tabParam! : 'packages';

  const setActiveTab = (key: Tab) => setSearchParams(key === 'packages' ? {} : { tab: key });

  return (
    <div className="space-y-3">
      <div className="flex items-start justify-between animate-fade-up">
        <h1 className="font-display text-2xl italic text-text-primary tracking-tight">
          Software Inventory
        </h1>
      </div>

      <div className="flex items-center gap-0.5 animate-fade-up delay-1">
        {tabs.map((tab) => (
          <button
            key={tab.key}
            onClick={() => setActiveTab(tab.key)}
            className={cn(
              'px-4 py-2 rounded-lg text-sm font-medium transition-all',
              activeTab === tab.key
                ? 'text-accent bg-accent-dim'
                : 'text-text-secondary hover:text-text-primary hover:bg-bg-hover'
            )}
          >
            {tab.label}
          </button>
        ))}
      </div>

      {activeTab === 'packages' && <PackageSearch />}
      {activeTab === 'unreported' && <UnreportedCvesList />}
    </div>
  );
}

function PackageSearch() {
  const [searchValue, setSearchValue] = useState('');
  const [searchQuery, setSearchQuery] = useState('');
  const [page, setPage] = useState(0);
  const debounceRef = useRef<ReturnType<typeof setTimeout>>(undefined);

  const handleSearchChange = useCallback((value: string) => {
    setSearchValue(value);
    clearTimeout(debounceRef.current);
    debounceRef.current = setTimeout(() => {
      setSearchQuery(value);
      setPage(0);
    }, 400);
  }, []);

  const { data: searchResults, isLoading } = useQuery({
    queryKey: ['package-search', searchQuery, page],
    queryFn: () => sbomService.searchPackages(searchQuery, undefined, page),
    enabled: searchQuery.length >= 2,
  });

  const showSearch = searchQuery.length >= 2;
  const totalElements = searchResults?.total_elements;
  const totalPages = searchResults?.total_pages;
  const results = searchResults?.content;

  return (
    <>
      {showSearch && totalElements !== undefined && (
        <p className="text-sm text-text-secondary -mt-1">
          {`${totalElements.toLocaleString()} packages matching "${searchQuery}"`}
        </p>
      )}

      <div className="bg-bg-secondary border border-border rounded-2xl px-[18px] py-3.5 flex items-center gap-3">
        <div className="flex items-center gap-2 bg-bg-tertiary border border-border rounded-lg px-3 py-2 min-w-[300px] flex-1">
          <Search className="h-3.5 w-3.5 text-text-tertiary flex-shrink-0" />
          <input
            type="text"
            placeholder="Search packages across fleet (e.g. openssl, log4j, curl)..."
            value={searchValue}
            onChange={(e) => handleSearchChange(e.target.value)}
            className="bg-transparent border-none outline-none text-sm text-text-primary w-full placeholder:text-text-tertiary"
          />
        </div>
      </div>

      <div className="bg-bg-secondary border border-border rounded-2xl overflow-hidden">
        {showSearch && isLoading ? (
          <div className="px-6 py-12 text-center">
            <div className="inline-block h-5 w-5 border-2 border-accent border-t-transparent rounded-full animate-spin" />
          </div>
        ) : !results?.length ? (
          <div className="px-6 py-12 text-center">
            <Package className="h-8 w-8 text-text-tertiary mx-auto mb-3" />
            <p className="text-sm text-text-tertiary">
              {showSearch
                ? `No packages found matching "${searchQuery}"`
                : 'Type at least two characters to search the packages of all images.'}
            </p>
          </div>
        ) : (
          <>
            <table className="w-full">
              <thead>
                <tr className="border-b border-border">
                  <th className="px-5 py-3 text-left text-caption font-bold tracking-[0.1em] uppercase text-text-tertiary">Package</th>
                  <th className="px-5 py-3 text-left text-caption font-bold tracking-[0.1em] uppercase text-text-tertiary">Version</th>
                  <th className="px-5 py-3 text-left text-caption font-bold tracking-[0.1em] uppercase text-text-tertiary">Type</th>
                  <th className="px-5 py-3 text-left text-caption font-bold tracking-[0.1em] uppercase text-text-tertiary">License</th>
                  <th className="px-5 py-3 text-left text-caption font-bold tracking-[0.1em] uppercase text-text-tertiary">Image</th>
                </tr>
              </thead>
              <tbody>
                {results.map((pkg, i) => (
                  <tr key={`${pkg.name}-${pkg.version}-${i}`} className="border-b border-border/50 last:border-b-0 hover:bg-bg-hover transition-colors">
                    <td className="px-5 py-3.5">
                      <span className="font-mono text-sm font-medium text-text-primary">{pkg.name}</span>
                    </td>
                    <td className="px-5 py-3.5">
                      <span className="font-mono text-xs text-text-secondary">{pkg.version}</span>
                    </td>
                    <td className="px-5 py-3.5">
                      {pkg.type && (
                        <span className="inline-flex items-center px-2 py-0.5 rounded text-micro font-mono font-medium bg-bg-tertiary text-text-secondary border border-border">
                          {pkg.type}
                        </span>
                      )}
                    </td>
                    <td className="px-5 py-3.5 text-xs text-text-secondary">{pkg.license || '-'}</td>
                    <td className="px-5 py-3.5">
                      <ImageRef references={pkg.image_reference} className="text-caption w-full" />
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>

            {totalPages !== undefined && (
              <Pagination page={page} totalPages={totalPages} onPageChange={setPage} />
            )}
          </>
        )}
      </div>
    </>
  );
}
